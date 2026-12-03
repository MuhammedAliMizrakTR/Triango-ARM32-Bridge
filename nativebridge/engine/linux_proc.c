/* SPDX-License-Identifier: MIT */
/*
 * Guest process entry: run an arm32 Linux executable to completion.
 *
 * This is the piece the probe needs.  On an Oryon-class SoC the kernel answers
 * `execve()` of an EM_ARM ELF with ENOEXEC because AArch32 EL0 does not exist;
 * here the same file is parsed, mapped into the low-4 GB guest arena, given a
 * Linux ARM process stack (argc/argv/envp/auxv) and executed by the
 * interpreter/JIT with syscalls emulated by linux_abi.c.
 *
 * Scope: a single static ET_EXEC (or PIE ET_DYN) image.  Dynamically linked
 * binaries need ld-linux.so loading the 32-bit bionic/glibc tree, which is the
 * next stage and is refused with a precise message instead of a bogus result.
 */
#include "engine_internal.h"

#include <elf.h>
#include <errno.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#define AT_NULL 0
#define AT_PHDR 3
#define AT_PHENT 4
#define AT_PHNUM 5
#define AT_PAGESZ 6
#define AT_BASE 7
#define AT_ENTRY 9
#define AT_UID 11
#define AT_EUID 12
#define AT_GID 13
#define AT_EGID 14
#define AT_SECURE 23
#define AT_EXECFN 31

#define USER_STACK_SIZE (8u << 20)

/* Where the loader puts the initial stack inside the arena. */
#define STACK_TOP_ALIGN 16u

static uint32_t push_string(t32_space *mem, uint32_t *sp, const char *s)
{
	size_t n = strlen(s) + 1;
	uint8_t *p;
	uint32_t addr;

	*sp -= (uint32_t)n;
	*sp &= ~3u;
	p = t32_ptr(mem, *sp, (uint32_t)n);
	if (!p)
		return 0;
	memcpy(p, s, n);
	addr = *sp;
	return addr;
}

/*
 * Builds the ABI stack:
 *   argc, argv[], NULL, envp[], NULL, auxv pairs (2 words each), NULL/0
 */
static int build_stack(t32_space *mem, uint32_t stack_base, uint32_t stack_size,
		       uint32_t entry, uint32_t phdr, uint32_t phent,
		       uint32_t phnum, int argc, char **argv, char **envp,
		       uint32_t *sp_out)
{
	uint32_t sp = stack_base + stack_size;
	uint32_t argv_addr[64];
	uint32_t envp_addr[64];
	int envc = 0, i;
	uint8_t *p;

	if (argc > 64)
		argc = 64;
	if (envp)
		while (envp[envc] && envc < 63)
			envc++;

	/* strings first (high addresses), then the pointer block */
	for (i = 0; i < envc; i++)
		envp_addr[i] = push_string(mem, &sp, envp[i]);
	for (i = argc - 1; i >= 0; i--)
		argv_addr[i] = push_string(mem, &sp, argv[i]);

	/* auxv: 12 pairs + AT_NULL pair = 13 pairs = 26 words */
	sp -= (uint32_t)(26 * 4 + (argc + 1 + envc + 1) * 4);
	sp &= ~(STACK_TOP_ALIGN - 1);

	p = t32_ptr(mem, sp, (uint32_t)((argc + 1 + envc + 1 + 26) * 4));
	if (!p)
		return -EINVAL;

	{
		uint32_t words[2 + 64 + 1 + 64 + 1 + 26];
		int w = 0;

		words[w++] = (uint32_t)argc;
		for (i = 0; i < argc; i++)
			words[w++] = argv_addr[i];
		words[w++] = 0;
		for (i = 0; i < envc; i++)
			words[w++] = envp_addr[i];
		words[w++] = 0;

		words[w++] = AT_PAGESZ;  words[w++] = 4096;
		words[w++] = AT_PHDR;    words[w++] = phdr;
		words[w++] = AT_PHENT;   words[w++] = phent;
		words[w++] = AT_PHNUM;   words[w++] = phnum;
		words[w++] = AT_ENTRY;   words[w++] = entry;
		words[w++] = AT_BASE;    words[w++] = 0;
		words[w++] = AT_UID;     words[w++] = 0;
		words[w++] = AT_EUID;    words[w++] = 0;
		words[w++] = AT_GID;     words[w++] = 0;
		words[w++] = AT_EGID;    words[w++] = 0;
		words[w++] = AT_SECURE;  words[w++] = 0;
		words[w++] = AT_NULL;    words[w++] = 0;

		memcpy(p, words, (size_t)w * 4);
	}
	*sp_out = sp;
	return 0;
}

static int parse_elf(const uint8_t *img, size_t size, Elf32_Ehdr *eh)
{
	if (size < sizeof(*eh))
		return -ENOEXEC;
	memcpy(eh, img, sizeof(*eh));
	if (memcmp(eh->e_ident, ELFMAG, SELFMAG) != 0)
		return -ENOEXEC;
	if (eh->e_ident[EI_CLASS] != ELFCLASS32)
		return -ENOEXEC;
	if (eh->e_machine != EM_ARM)
		return -ENOEXEC;
	return 0;
}

int t32_linux_run_file(t32_space *mem, const char *path, int argc, char **argv,
		       char **envp, t32_cpu *cpu, int *exit_code, char *err,
		       size_t errlen)
{
	FILE *f;
	long size;
	uint8_t *img = NULL;
	Elf32_Ehdr eh;
	Elf32_Phdr ph;
	int i, rc = -1;
	uint32_t entry = 0, phdr_guest = 0, stack_base = 0, sp = 0;
	uint32_t phnum = 0, phent = 0;
	void *stack;

	if (err && errlen)
		err[0] = 0;
	if (exit_code)
		*exit_code = 0;

	f = fopen(path, "rb");
	if (!f) {
		if (err)
			snprintf(err, errlen, "açılamadı: %s (%s)", path, strerror(errno));
		return -ENOENT;
	}
	fseek(f, 0, SEEK_END);
	size = ftell(f);
	fseek(f, 0, SEEK_SET);
	if (size <= 0 || size > (64L << 20)) {
		fclose(f);
		if (err)
			snprintf(err, errlen, "geçersiz boyut: %s", path);
		return -ENOEXEC;
	}
	img = malloc((size_t)size);
	if (!img || fread(img, 1, (size_t)size, f) != (size_t)size) {
		fclose(f);
		free(img);
		if (err)
			snprintf(err, errlen, "okunamadı: %s", path);
		return -EIO;
	}
	fclose(f);

	if ((rc = parse_elf(img, (size_t)size, &eh)) < 0) {
		if (err)
			snprintf(err, errlen, "ELF32/EM_ARM değil: %s", path);
		free(img);
		return rc;
	}

	/*
	 * ET_DYN (PIE) images describe themselves relative to base 0, which is
	 * not mappable; give them a fixed arena base and shift every address.
	 */
	uint32_t load_base = 0;

	if (eh.e_type == ET_DYN)
		load_base = 0x20000000u;

	/* Program headers → PT_LOAD mappings */
	phnum = eh.e_phnum;
	phent = eh.e_phentsize;
	for (i = 0; i < (int)phnum; i++) {
		long off = (long)eh.e_phoff + (long)i * eh.e_phentsize;

		if (off < 0 || off + (long)sizeof(ph) > size)
			break;
		memcpy(&ph, img + off, sizeof(ph));
		if (ph.p_type != PT_LOAD)
			continue;
		{
			uint32_t vaddr = (ph.p_vaddr & ~0xfffu) + load_base;
			uint32_t vend = (ph.p_vaddr + ph.p_memsz + load_base + 0xfffu) & ~0xfffu;
			uint32_t len = vend - vaddr;
			uint32_t fileoff = ph.p_offset & ~0xfffu;
			const void *init = img + fileoff;
			uint32_t initlen = ph.p_filesz + (ph.p_offset - fileoff);

			if (fileoff + initlen > (uint32_t)size)
				initlen = (uint32_t)size - fileoff;
			if (!t32_map_fixed(mem, vaddr, len, init, initlen)) {
				if (err)
					snprintf(err, errlen,
						 "PT_LOAD eşlenemedi (0x%08x, %u bayt)", vaddr, len);
				free(img);
				return -ENOMEM;
			}
		}
	}
	entry = eh.e_entry + load_base;
	/* AT_PHDR: where the program headers live in guest memory */
	phdr_guest = load_base + (uint32_t)eh.e_phoff;
	free(img);

	if (entry == 0) {
		if (err)
			snprintf(err, errlen, "giriş noktası yok");
		return -ENOEXEC;
	}

	stack = t32_map(mem, USER_STACK_SIZE, &stack_base);
	if (!stack) {
		if (err)
			snprintf(err, errlen, "yığın ayrılamadı");
		return -ENOMEM;
	}
	if (build_stack(mem, stack_base, USER_STACK_SIZE, entry, phdr_guest, phent,
			phnum, argc, argv, envp, &sp) < 0) {
		if (err)
			snprintf(err, errlen, "yığın kurulamadı");
		return -ENOMEM;
	}

	memset(cpu, 0, sizeof(*cpu));
	cpu->mem = mem;
	cpu->r[13] = sp;
	cpu->r[14] = T32_LR_SENTINEL;
	cpu->cpsr = 0; /* ARM state */
	cpu->insn_budget = 4000000000ull;

	{
		uint32_t pc = entry;
		int guard = 0;

		for (;;) {
			uint32_t npc = pc + 4;

			if (pc == T32_LR_SENTINEL)
				break;
			if (cpu->insn_budget-- == 0) {
				cpu->trap = T32_TRAP_LIMIT;
				break;
			}
			if (!t32_fallback_step(cpu, pc, &npc)) {
				/* fallback_step handles both states */
			}
			if (cpu->trap == T32_TRAP_EXIT) {
				if (exit_code)
					*exit_code = (int)cpu->r[0];
				rc = 0;
				break;
			}
			if (cpu->trap) {
				if (err)
					snprintf(err, errlen,
						 "çalışma durdu: trap %d @ 0x%08x (insn 0x%08x)",
						 cpu->trap, cpu->trap_pc, cpu->trap_insn);
				rc = -EFAULT;
				break;
			}
			if (npc == pc) {
				/* no progress: illegal self-loop */
				if (err)
					snprintf(err, errlen, "sonsuz döngü @ 0x%08x", pc);
				rc = -EFAULT;
				break;
			}
			pc = npc;
			if (++guard < 0) {
				rc = -EFAULT;
				break;
			}
		}
	}
	if (cpu->trap == 0 && rc != 0)
		rc = 0;
	return rc;
}

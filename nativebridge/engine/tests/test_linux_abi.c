/* SPDX-License-Identifier: MIT */
/*
 * Unit tests for the Linux EABI syscall layer: file I/O round-trip through the
 * guest fd table, stat64 layout, uname identity and the error paths that must
 * be refused rather than faked (ioctl, fork-less clone).
 */
#include "../engine/engine_internal.h"

#include <fcntl.h>
#include <stdio.h>
#include <string.h>
#include <unistd.h>

static int failures;

#define CHECK(cond, msg)                                                       \
	do {                                                                   \
		if (!(cond)) {                                                 \
			printf("FAIL: %s (line %d)\n", msg, __LINE__);          \
			failures++;                                            \
		}                                                             \
	} while (0)

static uint8_t *gptr(t32_space *sp, uint32_t addr, uint32_t len)
{
	return t32_ptr(sp, addr, len);
}

int main(void)
{
	t32_space sp;
	t32_cpu cpu;
	uint32_t buf = 0, name = 0, un = 0;
	int32_t fd, n;

	t32_space_init(&sp);
	memset(&cpu, 0, sizeof(cpu));
	cpu.mem = &sp;

	/* guest buffer + path string */
	gptr(&sp, 0, 0);
	{
		uint32_t gb;

		CHECK(t32_map(&sp, 0x10000, &gb) != NULL, "map guest scratch");
		buf = gb;
		t32_map(&sp, 0x1000, &name);
		strcpy((char *)gptr(&sp, name, 32), "/tmp/triango_abi_test.txt");
	}

	/* write → close → open → read round trip */
	fd = t32_linux_dispatch(&cpu, 5 /*open*/, name, O_CREAT | O_RDWR | O_TRUNC,
				0644, 0, 0, 0);
	CHECK(fd >= 3, "open returns a guest fd");
	strcpy((char *)gptr(&sp, buf, 32), "merhaba triango");
	n = t32_linux_dispatch(&cpu, 4 /*write*/, (uint32_t)fd, buf, 15, 0, 0, 0);
	CHECK(n == 15, "write reports 15 bytes");
	CHECK(t32_linux_dispatch(&cpu, 6 /*close*/, (uint32_t)fd, 0, 0, 0, 0, 0) == 0,
	      "close succeeds");

	CHECK(t32_linux_dispatch(&cpu, 5, name, O_RDONLY, 0, 0, 0, 0) >= 3,
	      "reopen works");
	fd = t32_linux_dispatch(&cpu, 5, name, O_RDONLY, 0, 0, 0, 0);
	memset(gptr(&sp, buf, 32), 0, 32);
	n = t32_linux_dispatch(&cpu, 3 /*read*/, (uint32_t)fd, buf, 32, 0, 0, 0);
	CHECK(n == 15, "read returns the written length");
	CHECK(strcmp((char *)gptr(&sp, buf, 32), "merhaba triango") == 0,
	      "content survives the round trip");
	t32_linux_dispatch(&cpu, 6, (uint32_t)fd, 0, 0, 0, 0, 0);

	/* stat64 */
	CHECK(t32_linux_dispatch(&cpu, 195 /*stat64*/, name, buf, 0, 0, 0, 0) == 0,
	      "stat64 succeeds");
	{
		struct {
			uint64_t dev;
			uint32_t pad1, ino, mode;
		} *st = (void *)gptr(&sp, buf, 64);

		CHECK((st->mode & 0170000) == 0100000, "stat64 mode marks a regular file");
	}

	/* uname must report the guest, never the host */
	t32_map(&sp, 0x1000, &un);
	CHECK(t32_linux_dispatch(&cpu, 122 /*uname*/, un, 0, 0, 0, 0, 0) == 0,
	      "uname succeeds");
	CHECK(strcmp((char *)gptr(&sp, un + 65 * 4, 16), "armv7l") == 0,
	      "uname machine is armv7l");

	/* refusals, not lies */
	CHECK(t32_linux_dispatch(&cpu, 54 /*ioctl*/, 1, 0, 0, 0, 0, 0) == -25,
	      "ioctl is refused with ENOTTY");
	CHECK(t32_linux_dispatch(&cpu, 120 /*clone*/, 0, 0, 0, 0, 0, 0) == -38,
	      "clone is refused with ENOSYS");

	/* exit marks the CPU so the interpreter unwinds */
	cpu.trap = 0;
	t32_linux_dispatch(&cpu, 1 /*exit*/, 7, 0, 0, 0, 0, 0);
	CHECK(cpu.trap == T32_TRAP_EXIT && cpu.r[0] == 7, "exit stores status + trap");

	unlink("/tmp/triango_abi_test.txt");
	printf("linux-abi tests: %s (%d failure%s)\n", failures ? "FAIL" : "PASS",
	       failures, failures == 1 ? "" : "s");
	return failures ? 1 : 0;
}

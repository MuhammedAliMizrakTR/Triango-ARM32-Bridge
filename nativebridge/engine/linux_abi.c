/* SPDX-License-Identifier: MIT */
/*
 * Linux ARM (EABI) syscall layer.
 *
 * This is what makes the engine able to run a *real* arm32 Linux executable on
 * a host whose kernel has no AArch32 (CONFIG_COMPAT) support at all — the exact
 * situation on SM8750/SM8850 (Snapdragon 8 Elite / 8 Elite Gen 5, Oryon).
 *
 * The CPU core stops with T32_TRAP_SVC on `svc #0`; t32_linux_dispatch()
 * decodes the ARM EABI register convention (r7 = number, r0..r5 = args) and
 * performs the equivalent host operation.  Pointers are 32-bit guest
 * addresses, translated through t32_ptr().
 *
 * Deliberate limits (documented, not hidden):
 *   - only the flat single-process model: no fork(), no execve(), no clone()
 *     (threads arrive in a later stage; the API is already thread-aware)
 *   - mmap/mprotect/unmap are heap operations inside the low-4 GB arena
 *   - ioctls are refused with ENOTTY rather than half-emulated
 */
#include "engine_internal.h"

#include <errno.h>
#include <fcntl.h>
#include <stdarg.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/stat.h>
#include <sys/types.h>
#include <time.h>
#include <unistd.h>

/* ARM EABI numbers (asm/unistd-eabi.h) — only what we implement. */
#define NR_exit 1
#define NR_read 3
#define NR_write 4
#define NR_open 5
#define NR_close 6
#define NR_brk 45
#define NR_ioctl 54
#define NR_lseek 19
#define NR_unlink 10
#define NR_getpid 20
#define NR_getuid 24
#define NR_geteuid 49
#define NR_kill 37
#define NR_dup 41
#define NR_dup2 63
#define NR_pipe 42
#define NR_nanosleep 162
#define NR_clock_gettime 263
#define NR_gettimeofday 78
#define NR_munmap 91
#define NR_mprotect 125
#define NR_mmap2 192
#define NR_ftruncate 93
#define NR_fstat64 197
#define NR_mkdir 39
#define NR_rmdir 40
#define NR_rename 38
#define NR_faccessat 334
#define NR_exit_group 248
#define NR_set_tid_address 256
#define NR_gettid 224
#define NR_writev 146
#define NR_readv 145
#define NR_stat64 195
#define NR_lstat64 196
#define NR_fcntl 55
#define NR_llseek 140
#define NR_getdents64 217
#define NR_uname 122
#define NR_tgkill 268
#define NR_rt_sigaction 67
#define NR_rt_sigprocmask 175
#define NR_set_robust_list 338
#define NR_getrandom 384

/* Host-side file descriptor table: guest fd -> host fd. */
#define T32_MAX_FD 256
static int g_fdmap[T32_MAX_FD];
static int g_fdmap_ready;

static void fdmap_init(void)
{
	int i;

	if (g_fdmap_ready)
		return;
	for (i = 0; i < T32_MAX_FD; i++)
		g_fdmap[i] = -1;
	/* 0,1,2 stay identity so stdio works without setup */
	g_fdmap[0] = 0;
	g_fdmap[1] = 1;
	g_fdmap[2] = 2;
	g_fdmap_ready = 1;
}

static int g2h(int gfd)
{
	fdmap_init();
	if (gfd < 0 || gfd >= T32_MAX_FD)
		return -1;
	return g_fdmap[gfd];
}

static int h2g(int hfd)
{
	int i;

	fdmap_init();
	for (i = 0; i < T32_MAX_FD; i++)
		if (g_fdmap[i] == hfd)
			return i;
	for (i = 3; i < T32_MAX_FD; i++) {
		if (g_fdmap[i] < 0) {
			g_fdmap[i] = hfd;
			return i;
		}
	}
	return -1;
}

/* 32-bit guest struct stat (arm EABI layout, as far as tools read it). */
struct t32_stat {
	uint64_t st_dev;
	uint32_t __pad1;
	uint32_t st_ino;
	uint32_t st_mode;
	uint32_t st_nlink;
	uint32_t st_uid;
	uint32_t st_gid;
	uint64_t st_rdev;
	uint32_t __pad2;
	int64_t st_size;
	int32_t st_blksize;
	int32_t __pad3;
	int64_t st_blocks;
	int32_t t_atime;
	uint32_t t_atime_nsec;
	int32_t t_mtime;
	uint32_t t_mtime_nsec;
	int32_t t_ctime;
	uint32_t t_ctime_nsec;
	uint32_t __unused4;
	uint32_t __unused5;
};

/* Copies a NUL-terminated guest string with an upper bound. */
static int gstr(t32_space *mem, uint32_t gaddr, char *out, size_t cap)
{
	size_t i;

	if (!cap)
		return -EINVAL;
	for (i = 0; i + 1 < cap; i++) {
		uint8_t *p = t32_ptr(mem, gaddr + (uint32_t)i, 1);

		if (!p)
			return -EFAULT;
		out[i] = (char)*p;
		if (!out[i])
			return 0;
	}
	out[cap - 1] = 0;
	return -ENAMETOOLONG;
}

int32_t t32_linux_dispatch(t32_cpu *c, uint32_t nr, uint32_t a0, uint32_t a1,
			   uint32_t a2, uint32_t a3, uint32_t a4, uint32_t a5)
{
	t32_space *mem = c->mem;
	int fd, hfd, r;
	char path[512];
	uint8_t *p;

	(void)a4;
	(void)a5;
	switch (nr) {
	case NR_write:
	case NR_read: {
		hfd = g2h((int)a0);
		if (hfd < 0)
			return -EBADF;
		p = t32_ptr(mem, a1, a2);
		if (!p)
			return -EFAULT;
		r = (int)(nr == NR_write ? write(hfd, p, a2) : read(hfd, p, a2));
		return r < 0 ? -errno : r;
	}
	case NR_open: {
		int flags;

		if ((r = gstr(mem, a0, path, sizeof(path))) < 0)
			return r;
		flags = (int)a1;
		/* guest O_* match the generic values on arm/arm64 */
		hfd = open(path, flags, (mode_t)a2);
		if (hfd < 0)
			return -errno;
		r = h2g(hfd);
		if (r < 0) {
			close(hfd);
			return -EMFILE;
		}
		return r;
	}
	case NR_close:
		hfd = g2h((int)a0);
		if (hfd < 0)
			return -EBADF;
		r = close(hfd);
		if (r < 0)
			return -errno;
		/* release the guest slot */
		{
			int i;

			for (i = 0; i < T32_MAX_FD; i++)
				if (g_fdmap[i] == hfd)
					g_fdmap[i] = -1;
		}
		return 0;
	case NR_lseek:
		hfd = g2h((int)a0);
		if (hfd < 0)
			return -EBADF;
		r = (int)lseek(hfd, (off_t)(int32_t)a1, (int)a2);
		return r < 0 ? -errno : r;
	case NR_ftruncate:
		hfd = g2h((int)a0);
		if (hfd < 0)
			return -EBADF;
		return ftruncate(hfd, (off_t)(int32_t)a1) < 0 ? -errno : 0;
	case NR_fcntl:
		hfd = g2h((int)a0);
		if (hfd < 0)
			return -EBADF;
		r = fcntl(hfd, (int)a1, (int)a2);
		return r < 0 ? -errno : r;
	case NR_ioctl:
		/* No generic translation exists; refuse instead of lying. */
		return -ENOTTY;
	case NR_mkdir:
		if ((r = gstr(mem, a0, path, sizeof(path))) < 0)
			return r;
		return mkdir(path, (mode_t)a1) < 0 ? -errno : 0;
	case NR_rmdir:
		if ((r = gstr(mem, a0, path, sizeof(path))) < 0)
			return r;
		return rmdir(path) < 0 ? -errno : 0;
	case NR_unlink:
		if ((r = gstr(mem, a0, path, sizeof(path))) < 0)
			return r;
		return unlink(path) < 0 ? -errno : 0;
	case NR_rename:
		if ((r = gstr(mem, a0, path, sizeof(path))) < 0)
			return r;
		{
			char to[512];

			if ((r = gstr(mem, a1, to, sizeof(to))) < 0)
				return r;
			return rename(path, to) < 0 ? -errno : 0;
		}
	case NR_stat64:
	case NR_lstat64:
		if ((r = gstr(mem, a0, path, sizeof(path))) < 0)
			return r;
		{
			struct stat hs;
			struct t32_stat s;

			r = (nr == NR_stat64) ? stat(path, &hs) : lstat(path, &hs);
			if (r < 0)
				return -errno;
			memset(&s, 0, sizeof(s));
			s.st_dev = (uint64_t)hs.st_dev;
			s.st_ino = (uint32_t)hs.st_ino;
			s.st_mode = (uint32_t)hs.st_mode;
			s.st_nlink = (uint32_t)hs.st_nlink;
			s.st_uid = (uint32_t)hs.st_uid;
			s.st_gid = (uint32_t)hs.st_gid;
			s.st_size = (int64_t)hs.st_size;
			s.st_blksize = 4096;
			s.st_blocks = (int64_t)hs.st_blocks;
			s.t_atime = (int32_t)hs.st_atime;
			s.t_mtime = (int32_t)hs.st_mtime;
			s.t_ctime = (int32_t)hs.st_ctime;
			p = t32_ptr(mem, a1, sizeof(s));
			if (!p)
				return -EFAULT;
			memcpy(p, &s, sizeof(s));
			return 0;
		}
	case NR_fstat64:
		hfd = g2h((int)a0);
		if (hfd < 0)
			return -EBADF;
		{
			struct stat hs;
			struct t32_stat s;

			if (fstat(hfd, &hs) < 0)
				return -errno;
			memset(&s, 0, sizeof(s));
			s.st_mode = (uint32_t)hs.st_mode;
			s.st_size = (int64_t)hs.st_size;
			s.st_nlink = (uint32_t)hs.st_nlink;
			s.st_uid = (uint32_t)hs.st_uid;
			s.st_gid = (uint32_t)hs.st_gid;
			s.st_blksize = 4096;
			s.st_ino = (uint32_t)hs.st_ino;
			s.st_dev = (uint64_t)hs.st_dev;
			p = t32_ptr(mem, a1, sizeof(s));
			if (!p)
				return -EFAULT;
			memcpy(p, &s, sizeof(s));
			return 0;
		}
	case NR_brk: {
		uint32_t cur = mem->brk_hint;

		/*
		 * Simplest correct-enough model: the arena is bump allocated, so a
		 * brk request inside the arena is granted by advancing the hint;
		 * anything else is refused with the current break (the classic
		 * "glibc grows the heap" loop).  Real growth goes through mmap2.
		 */
		if (a0 == 0)
			return (int32_t)cur;
		if (a0 > cur && a0 - cur < (16u << 20)) {
			mem->brk_hint = a0;
			return (int32_t)a0;
		}
		if (a0 < cur) {
			mem->brk_hint = a0;
			return (int32_t)a0;
		}
		return (int32_t)cur;
	}
	case NR_mmap2: {
		/* r0=addr r1=len r2=prot r3=flags r4=fd r5=offset(pages) */
		uint32_t len = a1, gbase = 0;
		void *h;

		if (len == 0)
			return -EINVAL;
		len = (len + 0xfffu) & ~0xfffu;
		if (a0 && (a0 & 0xfffu) == 0 && a0 < 0xf0000000u)
			h = t32_map_fixed(mem, a0, len, NULL, 0);
		else
			h = t32_map(mem, len, &gbase);
		if (!h)
			return -ENOMEM;
		if (!gbase)
			gbase = a0;
		(void)a2;
		(void)a3;
		(void)a4;
		(void)a5;
		return (int32_t)gbase;
	}
	case NR_munmap:
		return 0; /* arena is process-lifetime; unmap is a no-op */
	case NR_mprotect:
		return 0;
	case NR_getpid:
	case NR_gettid:
		return (int32_t)getpid();
	case NR_getuid:
	case NR_geteuid:
		return (int32_t)getuid();
	case NR_set_tid_address:
	case NR_set_robust_list:
	case NR_rt_sigaction:
	case NR_rt_sigprocmask:
		return 0;
	case NR_nanosleep: {
		struct timespec ts;

		p = t32_ptr(mem, a0, 8);
		if (!p)
			return -EFAULT;
		memcpy(&ts, p, 8);
		nanosleep(&ts, NULL);
		return 0;
	}
	case NR_clock_gettime: {
		struct timespec ts;
		uint32_t out[2];

		clock_gettime(CLOCK_REALTIME, &ts);
		out[0] = (uint32_t)ts.tv_sec;
		out[1] = (uint32_t)ts.tv_nsec;
		p = t32_ptr(mem, a1, 8);
		if (!p)
			return -EFAULT;
		memcpy(p, out, 8);
		return 0;
	}
	case NR_gettimeofday: {
		struct timespec ts;
		uint32_t out[2];

		clock_gettime(CLOCK_REALTIME, &ts);
		out[0] = (uint32_t)ts.tv_sec;
		out[1] = (uint32_t)(ts.tv_nsec / 1000);
		if (a0) {
			p = t32_ptr(mem, a0, 8);
			if (!p)
				return -EFAULT;
			memcpy(p, out, 8);
		}
		return 0;
	}
	case NR_uname: {
		/* struct utsname: 6 × 65 bytes; report the guest, not the host. */
		static const char *const f[6] = {
			"Linux", "localhost", "5.10.0-triango-arm", "#1 SMP", "armv7l", "(none)"
		};
		int i;

		p = t32_ptr(mem, a0, 6 * 65);
		if (!p)
			return -EFAULT;
		memset(p, 0, 6 * 65);
		for (i = 0; i < 6; i++)
			strncpy((char *)p + i * 65, f[i], 64);
		return 0;
	}
	case NR_getrandom: {
		p = t32_ptr(mem, a0, a1);
		if (!p)
			return -EFAULT;
		for (r = 0; (uint32_t)r < a1; r++)
			p[r] = (uint8_t)(rand() & 0xff);
		return (int32_t)a1;
	}
	case NR_getdents64:
	case NR_writev:
	case NR_readv:
	case NR_pipe:
	case NR_dup:
	case NR_dup2:
	case NR_kill:
	case NR_tgkill:
	case NR_faccessat:
	case NR_llseek:
		/* implemented in stage 2 (stdio/directory walking); refuse loudly. */
		return -ENOSYS;
	case NR_exit:
	case NR_exit_group:
		/*
		 * Unwinding out of the interpreter: the caller inspects trap and
		 * r0.  We mark the CPU so t32_call() stops at the next iteration.
		 */
		c->trap = T32_TRAP_EXIT;
		c->r[0] = a0;
		return (int32_t)a0;
	default:
		return -ENOSYS;
	}
}

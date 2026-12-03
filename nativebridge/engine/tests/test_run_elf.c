/* SPDX-License-Identifier: MIT */
/*
 * Executes the real arm32 probe ELF (app/src/main/assets/triango_probe32)
 * through the Linux-ABI layer — the same 126-byte file the kernel refuses with
 * "not executable: 32-bit ELF file" on AArch32-less SoCs.
 *
 * Pass criterion: guest stdout receives "triango32\n" and the guest exits 0.
 */
#include "../engine/engine_internal.h"

#include <stdio.h>
#include <string.h>
#include <unistd.h>

int main(int argc, char **argv)
{
	t32_space mem;
	t32_cpu cpu;
	char err[256];
	int code = -1, rc;

	const char *path = argc > 1 ? argv[1] : "../app/src/main/assets/triango_probe32";

	setvbuf(stdout, NULL, _IONBF, 0);
	t32_space_init(&mem);

	/* The probe writes to fd 1; capture it so the check is real, not visual. */
	{
		int pipefd[2];
		int saved = dup(1);

		if (pipe(pipefd) != 0) {
			perror("pipe");
			return 2;
		}
		dup2(pipefd[1], 1);
		close(pipefd[1]);

		rc = t32_linux_run_file(&mem, path, 0, NULL, NULL, &cpu, &code, err,
					sizeof(err));

		dup2(saved, 1);
		close(saved);

		{
			char buf[256];
			ssize_t n = read(pipefd[0], buf, sizeof(buf) - 1);

			close(pipefd[0]);
			if (n < 0)
				n = 0;
			buf[n] = 0;
			printf("triango32-exec: rc=%d exit=%d out=%s", rc, code,
			       n ? buf : "(empty)\n");
			if (rc == 0 && strstr(buf, "triango32") && code == 0) {
				printf("triango32-exec: PASS\n");
				return 0;
			}
			printf("triango32-exec: FAIL err=%s\n", err);
			return 1;
		}
	}
}

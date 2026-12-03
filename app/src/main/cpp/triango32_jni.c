/* SPDX-License-Identifier: MIT */
/*
 * JNI surface for the Triango arm32 engine.
 *
 *   nativeProbe()            self-test: execute the bundled 126-byte ARM32 ELF
 *                            and report what it printed / its exit status
 *   nativeRun(path, argv[])  run any arm32 static ELF, return its exit code
 *   nativeEngineInfo()       interpreter/JIT availability for diagnostics
 *
 * Everything here runs *in the app process*: no root, no kernel module, no
 * binfmt registration.  That is what makes old arm32 binaries runnable on an
 * Oryon SoC whose cores have no AArch32 EL0.
 */
#include <jni.h>
#include <android/log.h>
#include <errno.h>
#include <fcntl.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <unistd.h>

#include "engine/engine_internal.h"

#define TAG "Triango32"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, TAG, __VA_ARGS__)

/* Runs `path` capturing everything the guest writes to fd 1/2. */
static int run_capture(const char *path, int argc, char **argv, char *out,
		       size_t outlen, char *err, size_t errlen, int *exit_code)
{
	t32_space mem;
	t32_cpu *cpu;
	int rc, saved_out, saved_err;
	int pfd[2];

	out[0] = 0;
	err[0] = 0;
	*exit_code = -1;

	cpu = calloc(1, sizeof(*cpu));
	if (!cpu) {
		snprintf(err, errlen, "bellek yetersiz");
		return -ENOMEM;
	}
	if (pipe(pfd) != 0) {
		free(cpu);
		snprintf(err, errlen, "pipe başarısız");
		return -EIO;
	}
	saved_out = dup(1);
	saved_err = dup(2);
	dup2(pfd[1], 1);
	dup2(pfd[1], 2);
	close(pfd[1]);

	t32_space_init(&mem);
	rc = t32_linux_run_file(&mem, path, argc, argv, NULL, cpu, exit_code, err,
				errlen);

	fflush(stdout);
	dup2(saved_out, 1);
	dup2(saved_err, 2);
	close(saved_out);
	close(saved_err);

	{
		ssize_t n = read(pfd[0], out, outlen - 1);

		if (n < 0)
			n = 0;
		out[n] = 0;
	}
	close(pfd[0]);
	free(cpu);
	return rc;
}

JNIEXPORT jstring JNICALL
Java_com_triango_mualiy_larp_arm_core_arm32_Arm32Engine_nativeProbe(
	JNIEnv *env, jobject thiz, jstring jpath)
{
	const char *path = (*env)->GetStringUTFChars(env, jpath, NULL);
	char out[512], err[512];
	int code = -1, rc;
	char result[1200];

	rc = run_capture(path, 0, NULL, out, sizeof(out), err, sizeof(err), &code);
	if (rc == 0 && code == 0 && strstr(out, "triango32")) {
		snprintf(result, sizeof(result), "OK|%d|%s", code, out);
	} else {
		snprintf(result, sizeof(result), "FAIL|rc=%d|exit=%d|out=%s|err=%s", rc,
			 code, out, err);
	}
	LOGI("nativeProbe: %s", result);
	(*env)->ReleaseStringUTFChars(env, jpath, path);
	return (*env)->NewStringUTF(env, result);
}

JNIEXPORT jint JNICALL
Java_com_triango_mualiy_larp_arm_core_arm32_Arm32Engine_nativeRun(
	JNIEnv *env, jobject thiz, jstring jpath, jobjectArray jargs, jstring jout)
{
	const char *path = (*env)->GetStringUTFChars(env, jpath, NULL);
	char out[8192], err[512];
	char *argv[16];
	int argc = 0, code = -1, rc, i;
	jclass string_class = (*env)->FindClass(env, "java/lang/String");

	if (jargs) {
		argc = (*env)->GetArrayLength(env, jargs);
		if (argc > 15)
			argc = 15;
		for (i = 0; i < argc; i++) {
			jstring s = (jstring)(*env)->GetObjectArrayElement(env, jargs, i);

			argv[i] = (char *)(*env)->GetStringUTFChars(env, s, NULL);
		}
	}
	(void)string_class;

	rc = run_capture(path, argc, argv, out, sizeof(out), err, sizeof(err), &code);

	(void)jout;
	(void)err;
	(*env)->ReleaseStringUTFChars(env, jpath, path);
	(void)thiz;
	return rc == 0 ? code : -1;
}

JNIEXPORT jstring JNICALL
Java_com_triango_mualiy_larp_arm_core_arm32_Arm32Engine_nativeInfo(
	JNIEnv *env, jobject thiz)
{
	char buf[256];

	snprintf(buf, sizeof(buf),
		 "triango32 engine: interpreter=arm+thumb2, vfp=on, jit=%s, abi=%s",
#if defined(__aarch64__)
		 "aarch64",
		 "arm64-v8a"
#elif defined(__arm__)
		 "arm32",
		 "armeabi-v7a"
#else
		 "x86",
		 "x86_64"
#endif
	);
	(void)thiz;
	return (*env)->NewStringUTF(env, buf);
}

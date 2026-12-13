/*
 * SoulTerm X - the pty the terminal runs on.
 *
 * A normal Android app can open /dev/ptmx itself; this is the same call Termux makes from its own
 * JNI (open, grantpt, unlockpt, ptsname, TIOCSCTTY), and it is the reason no root and no daemon are
 * needed. The pty is created OUTSIDE proot on purpose: proot is then handed the slave as fd 0/1/2,
 * so nothing about the pty depends on proot's syscall translation. That is exactly how proot-distro
 * gets an interactive shell under Termux.
 *
 * The window size is set before the shell starts, so bash never draws at 0x0, and resize() lets the
 * screen keep it in step with the widget.
 */
// _GNU_SOURCE keeps the host build honest (O_CLOEXEC, grantpt, unlockpt, ptsname, strdup are
// always declared on bionic, but not on glibc without it).
#define _GNU_SOURCE
#include <jni.h>
#include <fcntl.h>
#include <signal.h>
#include <stdlib.h>
#include <string.h>
#include <sys/ioctl.h>
#include <termios.h>
#include <unistd.h>

static char *to_c(JNIEnv *env, jstring s) {
    if (s == NULL) return NULL;
    const char *u = (*env)->GetStringUTFChars(env, s, NULL);
    if (u == NULL) return NULL;
    char *out = strdup(u);
    (*env)->ReleaseStringUTFChars(env, s, u);
    return out;
}

static char **to_argv(JNIEnv *env, jobjectArray arr) {
    if (arr == NULL) return NULL;
    jsize n = (*env)->GetArrayLength(env, arr);
    char **out = (char **) calloc((size_t) n + 1, sizeof(char *));
    if (out == NULL) return NULL;
    for (jsize i = 0; i < n; i++) {
        jstring s = (jstring) (*env)->GetObjectArrayElement(env, arr, i);
        out[i] = to_c(env, s);
        (*env)->DeleteLocalRef(env, s);
    }
    out[n] = NULL;
    return out;
}

static void free_argv(char **a) {
    if (a == NULL) return;
    for (int i = 0; a[i] != NULL; i++) free(a[i]);
    free(a);
}

/*
 * Start one command on a fresh pty. Returns {masterFd, pid}, or null when the pty could not be
 * created at all - the caller keeps a piped session for exactly that case.
 */
JNIEXPORT jintArray JNICALL
Java_com_soultechnologies_soultermx_term_Pty_open(JNIEnv *env, jobject thiz,
                                                  jstring jpath, jobjectArray jargv,
                                                  jobjectArray jenvp, jstring jcwd,
                                                  jint rows, jint cols) {
    (void) thiz;
    // Every JNI string is turned into C before the fork: a forked child of a JVM must not call
    // back into the VM, so the child only ever touches these plain C strings.
    char *path = to_c(env, jpath);
    char **argv = to_argv(env, jargv);
    char **envp = to_argv(env, jenvp);
    char *cwd = to_c(env, jcwd);
    if (path == NULL || argv == NULL || envp == NULL) {
        free(path); free_argv(argv); free_argv(envp); free(cwd);
        return NULL;
    }

    int master = open("/dev/ptmx", O_RDWR | O_CLOEXEC);
    if (master < 0) {
        free(path); free_argv(argv); free_argv(envp); free(cwd);
        return NULL;
    }
    if (grantpt(master) != 0 || unlockpt(master) != 0) {
        close(master);
        free(path); free_argv(argv); free_argv(envp); free(cwd);
        return NULL;
    }
    const char *slave_name = ptsname(master);
    if (slave_name == NULL) {
        close(master);
        free(path); free_argv(argv); free_argv(envp); free(cwd);
        return NULL;
    }
    int slave = open(slave_name, O_RDWR | O_CLOEXEC);
    if (slave < 0) {
        close(master);
        free(path); free_argv(argv); free_argv(envp); free(cwd);
        return NULL;
    }

    struct winsize ws;
    memset(&ws, 0, sizeof(ws));
    ws.ws_row = (unsigned short) (rows > 0 ? rows : 24);
    ws.ws_col = (unsigned short) (cols > 0 ? cols : 80);
    ioctl(master, TIOCSWINSZ, &ws);

    // UTF-8 in, flow control off: with IXON on, a Ctrl-S in the session freezes the display and
    // there is nothing on a phone to send Ctrl-Q.
    struct termios tios;
    if (tcgetattr(master, &tios) == 0) {
        tios.c_iflag |= IUTF8;
        tios.c_iflag &= ~(IXON | IXOFF);
        tcsetattr(master, TCSANOW, &tios);
    }

    pid_t pid = fork();
    if (pid < 0) {
        close(slave);
        close(master);
        free(path); free_argv(argv); free_argv(envp); free(cwd);
        return NULL;
    }
    if (pid == 0) {
        // The child: its own session, the slave as its controlling terminal and its three fds.
        setsid();
        ioctl(slave, TIOCSCTTY, 0);
        dup2(slave, STDIN_FILENO);
        dup2(slave, STDOUT_FILENO);
        dup2(slave, STDERR_FILENO);
        if (slave > STDERR_FILENO) close(slave);
        close(master);

        if (cwd != NULL && cwd[0] != '\0') chdir(cwd);
        execve(path, argv, envp);
        _exit(127);
    }

    close(slave);
    free(path); free_argv(argv); free_argv(envp); free(cwd);
    jintArray out = (*env)->NewIntArray(env, 2);
    if (out == NULL) {
        close(master);
        return NULL;
    }
    jint vals[2];
    vals[0] = (jint) master;
    vals[1] = (jint) pid;
    (*env)->SetIntArrayRegion(env, out, 0, 2, vals);
    return out;
}

JNIEXPORT void JNICALL
Java_com_soultechnologies_soultermx_term_Pty_resize(JNIEnv *env, jobject thiz, jint fd, jint rows,
                                                    jint cols) {
    (void) env;
    (void) thiz;
    if (fd < 0) return;
    struct winsize ws;
    memset(&ws, 0, sizeof(ws));
    ws.ws_row = (unsigned short) (rows > 0 ? rows : 24);
    ws.ws_col = (unsigned short) (cols > 0 ? cols : 80);
    ioctl((int) fd, TIOCSWINSZ, &ws);
}

/*
 * The child called setsid(), so it leads its own process group and one negative kill reaches it and
 * everything it started. SIGINT is what Ctrl-C sends and what a terminal does first.
 */
JNIEXPORT void JNICALL
Java_com_soultechnologies_soultermx_term_Pty_signalGroup(JNIEnv *env, jobject thiz, jint pid,
                                                         jint sig) {
    (void) env;
    (void) thiz;
    if (pid > 0) kill(-(pid_t) pid, (int) sig);
}

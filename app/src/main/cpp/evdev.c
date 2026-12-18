// Reads keyboards and mice directly from /dev/input (runs as shell via Shizuku).
#include <jni.h>
#include <linux/input.h>
#include <poll.h>
#include <fcntl.h>
#include <dirent.h>
#include <string.h>
#include <stdio.h>
#include <unistd.h>
#include <errno.h>
#include <pthread.h>
#include <sys/ioctl.h>

#define MAXDEV 32
#define LBITS (sizeof(long) * 8)
#define NLONGS(x) ((((x) - 1) / LBITS) + 1)
#define TEST(bit, arr) (((arr)[(bit) / LBITS] >> ((bit) % LBITS)) & 1UL)

static int fds[MAXDEV];
static int ndev = 0;
static int want_grab = 0;
static pthread_mutex_t mu = PTHREAD_MUTEX_INITIALIZER;

// 1 = mouse, 2 = keyboard, 3 = both, 0 = ignore
static int classify(int fd) {
    unsigned long ev[NLONGS(EV_MAX + 1)];
    unsigned long key[NLONGS(KEY_MAX + 1)];
    unsigned long rel[NLONGS(REL_MAX + 1)];
    memset(ev, 0, sizeof(ev));
    memset(key, 0, sizeof(key));
    memset(rel, 0, sizeof(rel));
    if (ioctl(fd, EVIOCGBIT(0, sizeof(ev)), ev) < 0) return 0;
    ioctl(fd, EVIOCGBIT(EV_KEY, sizeof(key)), key);
    ioctl(fd, EVIOCGBIT(EV_REL, sizeof(rel)), rel);
    int kind = 0;
    if (TEST(EV_REL, ev) && TEST(REL_X, rel) && TEST(REL_Y, rel) && TEST(BTN_LEFT, key)) kind |= 1;
    if (TEST(EV_KEY, ev) && TEST(KEY_A, key) && TEST(KEY_Z, key) && TEST(KEY_SPACE, key)) kind |= 2;
    return kind;
}

JNIEXPORT jstring JNICALL
Java_com_playora_mausmap_Native_scan(JNIEnv *env, jobject thiz) {
    char out[2048];
    size_t len = 0;
    int denied = 0;
    out[0] = 0;

    pthread_mutex_lock(&mu);
    for (int i = 0; i < ndev; i++) {
        if (want_grab) ioctl(fds[i], EVIOCGRAB, 0);
        close(fds[i]);
    }
    ndev = 0;

    DIR *d = opendir("/dev/input");
    if (!d) {
        snprintf(out, sizeof(out), "Nuk hapet /dev/input: %s", strerror(errno));
    } else {
        struct dirent *e;
        while ((e = readdir(d)) != NULL && ndev < MAXDEV) {
            if (strncmp(e->d_name, "event", 5) != 0) continue;
            char path[300];
            snprintf(path, sizeof(path), "/dev/input/%s", e->d_name);
            int fd = open(path, O_RDONLY | O_NONBLOCK | O_CLOEXEC);
            if (fd < 0) { if (errno == EACCES) denied++; continue; }
            int k = classify(fd);
            if (!k) { close(fd); continue; }
            char name[96] = "?";
            ioctl(fd, EVIOCGNAME(sizeof(name) - 1), name);
            if (want_grab) ioctl(fd, EVIOCGRAB, 1);
            fds[ndev++] = fd;
            const char *kind = k == 3 ? "Tastierë+Maus" : (k == 1 ? "Maus" : "Tastierë");
            if (len < sizeof(out) - 1) {
                int w = snprintf(out + len, sizeof(out) - len, "%s: %s\n", kind, name);
                if (w > 0) len += (size_t) w;
            }
        }
        closedir(d);
        if (ndev == 0) {
            if (denied > 0)
                snprintf(out, sizeof(out), "Pa leje për pajisjet hyrëse (%d). Shizuku duhet të punojë si ADB/shell.", denied);
            else
                snprintf(out, sizeof(out), "Nuk u gjet asnjë tastierë ose maus. Lidhe me OTG ose Bluetooth.");
        }
    }
    pthread_mutex_unlock(&mu);
    return (*env)->NewStringUTF(env, out);
}

// Fills buf with (type, code, value) triples. Returns count, 0 on timeout, -1 if a device was lost.
JNIEXPORT jint JNICALL
Java_com_playora_mausmap_Native_read(JNIEnv *env, jobject thiz, jintArray buf, jint timeoutMs) {
    struct pollfd p[MAXDEV];
    int n = ndev;
    for (int i = 0; i < n; i++) {
        p[i].fd = fds[i];
        p[i].events = POLLIN;
        p[i].revents = 0;
    }
    int r = poll(p, (nfds_t) n, timeoutMs);
    if (r <= 0) return 0;

    jint tmp[3 * 256];
    int cap = (*env)->GetArrayLength(env, buf) / 3;
    if (cap > 256) cap = 256;
    int count = 0, lost = 0;
    struct input_event ev[64];

    for (int i = 0; i < n && count < cap; i++) {
        if (p[i].revents & (POLLERR | POLLHUP | POLLNVAL)) { lost = 1; continue; }
        if (!(p[i].revents & POLLIN)) continue;
        int want = cap - count;
        if (want > 64) want = 64;
        ssize_t got = read(p[i].fd, ev, sizeof(struct input_event) * (size_t) want);
        if (got < 0) {
            if (errno != EAGAIN && errno != EINTR) lost = 1;
            continue;
        }
        int k = (int) (got / (ssize_t) sizeof(struct input_event));
        for (int j = 0; j < k; j++) {
            tmp[count * 3] = ev[j].type;
            tmp[count * 3 + 1] = ev[j].code;
            tmp[count * 3 + 2] = ev[j].value;
            count++;
        }
    }
    if (count > 0) (*env)->SetIntArrayRegion(env, buf, 0, count * 3, tmp);
    if (count == 0 && lost) return -1;
    return count;
}

// Exclusive grab: while on, Android itself no longer sees the keyboard/mouse.
JNIEXPORT jint JNICALL
Java_com_playora_mausmap_Native_grab(JNIEnv *env, jobject thiz, jboolean on) {
    int ok = 0;
    pthread_mutex_lock(&mu);
    want_grab = on ? 1 : 0;
    for (int i = 0; i < ndev; i++) {
        if (ioctl(fds[i], EVIOCGRAB, on ? 1 : 0) == 0) ok++;
    }
    pthread_mutex_unlock(&mu);
    return ok;
}

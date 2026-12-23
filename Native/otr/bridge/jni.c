#include <jni.h>
#include <stdlib.h>
#include <string.h>

extern char *BlabberOTRExecute(char *, int);
extern void BlabberOTRFree(char *);

JNIEXPORT jbyteArray JNICALL Java_eu_siacs_conversations_crypto_otr_NativeOtr_process
  (JNIEnv *env, jclass type, jbyteArray input) {
    (void)type;
    if (input == NULL) return NULL;
    jsize length = (*env)->GetArrayLength(env, input);
    if (length < 0 || length > 256 * 1024) return NULL;
    jbyte *bytes = (*env)->GetByteArrayElements(env, input, NULL);
    if (bytes == NULL) return NULL;
    char *result = BlabberOTRExecute((char *)bytes, length);
    (*env)->ReleaseByteArrayElements(env, input, bytes, JNI_ABORT);
    if (result == NULL) return NULL;
    size_t size = strlen(result);
    if (size > 512 * 1024) { BlabberOTRFree(result); return NULL; }
    jbyteArray output = (*env)->NewByteArray(env, (jsize)size);
    if (output != NULL) (*env)->SetByteArrayRegion(env, output, 0, (jsize)size, (const jbyte *)result);
    BlabberOTRFree(result);
    return output;
}

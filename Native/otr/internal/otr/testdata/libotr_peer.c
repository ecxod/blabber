/* Synthetic pipe peer for independent libotr interoperability tests. No network. */
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <gcrypt.h>
#include <libotr/proto.h>
#include <libotr/userstate.h>
#include <libotr/privkey.h>
#include <libotr/message.h>
#include <libotr/instag.h>

static OtrlUserState state;
static OtrlMessageAppOps ops;
static OtrlPolicy policy;
static OtrlPolicy get_policy(void *data, ConnContext *context) { (void)data; (void)context; return policy; }
static int logged_in(void *data, const char *account, const char *protocol, const char *recipient) {
    (void)data; (void)account; (void)protocol; (void)recipient; return 1;
}
static void inject(void *data, const char *account, const char *protocol, const char *recipient, const char *message) {
    (void)data; (void)account; (void)protocol; (void)recipient;
    puts(message); fflush(stdout);
}
static int max_size(void *data, ConnContext *context) { (void)data; (void)context; return 4096; }
int main(int argc, char **argv) {
    OTRL_INIT;
    policy = (argc > 1 && strcmp(argv[1], "2") == 0 ? OTRL_POLICY_ALLOW_V2 : OTRL_POLICY_ALLOW_V3) | OTRL_POLICY_REQUIRE_ENCRYPTION;
    state = otrl_userstate_create();
    FILE *keys = tmpfile(), *tags = tmpfile();
    if (!keys || !tags || otrl_privkey_generate_FILEp(state, keys, "bob", "xmpp") || otrl_instag_generate_FILEp(state, tags, "bob", "xmpp")) return 2;
    fclose(keys); fclose(tags);
    ops.policy = get_policy; ops.is_logged_in = logged_in; ops.inject_message = inject; ops.max_message_size = max_size;
    char *line = NULL; size_t capacity = 0; ssize_t length;
    while ((length = getline(&line, &capacity, stdin)) > 0) {
        if (length > 256 * 1024) return 3;
        if (line[length-1] == '\n') line[--length] = 0;
        char *plain = NULL; OtrlTLV *tlvs = NULL; ConnContext *context = NULL;
        int ignored = otrl_message_receiving(state, &ops, NULL, "bob", "xmpp", "alice", line, &plain, &tlvs, &context, NULL, NULL);
        if (!ignored && plain && context && context->msgstate == OTRL_MSGSTATE_ENCRYPTED) {
            size_t needed = strlen(plain) + 6;
            char *reply = calloc(needed, 1); if (!reply) return 4;
            snprintf(reply, needed, "echo:%s", plain);
            char *encrypted = NULL;
            gcry_error_t error = otrl_message_sending(state, &ops, NULL, "bob", "xmpp", "alice", OTRL_INSTAG_BEST,
                                                     reply, NULL, &encrypted, OTRL_FRAGMENT_SEND_SKIP, &context, NULL, NULL);
            memset(reply, 0, needed); free(reply);
            if (error || !encrypted || strncmp(encrypted, "?OTR:", 5) != 0) return 5;
            puts(encrypted); fflush(stdout); otrl_message_free(encrypted);
        }
        if (plain) otrl_message_free(plain);
        if (tlvs) otrl_tlv_free(tlvs);
    }
    free(line); otrl_userstate_free(state); return 0;
}

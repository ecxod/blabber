package otr3

import "testing"

func TestBlabberForgetsPendingPlaintext(t *testing.T) {
	c := &Conversation{}
	c.lastMessage(MessagePlaintext("sensitive fixture"))
	c.updateMayRetransmitTo(retransmitWithPrefix)
	retained := c.resend.pending()[0].m
	c.ForgetPendingPlaintext()
	if len(c.resend.pending()) != 0 || c.shouldRetransmit() {
		t.Fatal("An old message can be retried during a later authentication")
	}
	for _, b := range retained {
		if b != 0 {
			t.Fatal("The pending plaintext buffer was not wiped")
		}
	}
}

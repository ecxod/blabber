package otr3

// ForgetPendingPlaintext disables automatic library-level data retries. Blabber
// manages retries only after checking the peer fingerprint and live XMPP epoch.
// This changes retention/retry policy, not cryptographic operations or formats.
func (c *Conversation) ForgetPendingPlaintext() {
	c.resend.messages.Lock()
	defer c.resend.messages.Unlock()
	for _, message := range c.resend.messages.m {
		wipeBytes(message.m)
	}
	c.resend.messages.m = nil
	c.resend.mayRetransmit = noRetransmit
}

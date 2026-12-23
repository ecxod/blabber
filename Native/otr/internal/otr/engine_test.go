package otr

import (
	"encoding/json"
	"strings"
	"testing"

	"github.com/coyim/otr3"
)

func invoke(t *testing.T, r Request) Response {
	t.Helper()
	in, e := json.Marshal(r)
	if e != nil {
		t.Fatal(e)
	}
	defer clear(in)
	var out Response
	if e = json.Unmarshal(Execute(in), &out); e != nil {
		t.Fatal(e)
	}
	return out
}
func requireOK(t *testing.T, r Response) Response {
	t.Helper()
	if r.Error != "" {
		t.Fatal(r.Error)
	}
	return r
}
func TestInteroperabilityAndBoundaries(t *testing.T) {
	for _, version := range []int{2, 3} {
		t.Run(string(rune('0'+version)), func(t *testing.T) {
			aliceKey := requireOK(t, invoke(t, Request{Operation: "identity", Account: "alice@example.org"}))
			bobKey := requireOK(t, invoke(t, Request{Operation: "identity", Account: "bob@example.org"}))
			if len(aliceKey.OwnFingerprint) != 40 {
				t.Fatal("Missing standard OTR fingerprint")
			}
			_, ok, private := otr3.ParsePrivateKey(bobKey.Key)
			if !ok {
				t.Fatal("Could not load reference identity")
			}
			reference := &otr3.Conversation{}
			reference.SetOurKeys([]otr3.PrivateKey{private})
			if version == 2 {
				reference.Policies.AllowV2()
			} else {
				reference.Policies.AllowV3()
			}
			reference.Policies.RequireEncryption()
			reference.SetFragmentSize(4096)
			base := Request{Account: "alice@example.org", Peer: "bob@example.org/Desktop", Epoch: "xmpp-run-1"}
			request := func(op string, msg string) Response {
				r := base
				r.Operation = op
				r.Message = msg
				return invoke(t, r)
			}
			r := base
			r.Operation = "open"
			r.Key = aliceKey.Key
			requireOK(t, invoke(t, r))
			if response := request("send", "must never become plaintext"); response.Error == "" || len(response.Messages) != 0 {
				t.Fatal("Pre-session send must fail closed")
			}
			var queue []string
			queue = append(queue, requireOK(t, request("query", "")).Messages...)
			for n := 0; len(queue) > 0; n++ {
				if n > 64 {
					t.Fatal("Handshake loop")
				}
				wire := queue[0]
				queue = queue[1:]
				_, replies, e := reference.Receive(otr3.ValidMessage(wire))
				if e != nil {
					t.Fatal(e)
				}
				for _, reply := range replies {
					out := requireOK(t, request("receive", string(reply)))
					if out.Body != nil {
						t.Fatal("Handshake must not display a message")
					}
					queue = append(queue, out.Messages...)
				}
			}
			status := requireOK(t, request("status", ""))
			if !status.Secure || !reference.IsEncrypted() || status.PeerFingerprint != bobKey.OwnFingerprint {
				t.Fatal("Peer identity or session did not match")
			}
			text := strings.Repeat("Grüße <b>plain text</b> 🐦 ", 350)
			encrypted := requireOK(t, request("send", text))
			if len(encrypted.Messages) < 2 {
				t.Fatal("Expected interoperable fragmentation")
			}
			var recovered string
			for _, wire := range encrypted.Messages {
				if strings.Contains(wire, text[:30]) {
					t.Fatal("Plaintext escaped")
				}
				plain, _, e := reference.Receive(otr3.ValidMessage(wire))
				if e != nil {
					t.Fatal(e)
				}
				recovered += string(plain)
			}
			if recovered != text {
				t.Fatal("Reference implementation did not recover exact UTF-8 text")
			}
			// A plaintext payload inside a valid fragment is not authenticated.
			bait, e := reference.Send(otr3.ValidMessage(strings.Repeat("x", 7000)))
			if e != nil {
				t.Fatal(e)
			}
			prefix := strings.Split(string(bait[0]), ",")[0]
			forged := prefix + ",1,1,unauthenticated fragment text,"
			if result := request("receive", forged); result.Body != nil || result.Error == "" {
				t.Fatal("An OTR fragment envelope authenticated plaintext")
			}
			outgoing, e := reference.Send(otr3.ValidMessage("reply from reference"))
			if e != nil {
				t.Fatal(e)
			}
			out := requireOK(t, request("receive", string(outgoing[0])))
			if out.Body == nil || *out.Body != "reply from reference" {
				t.Fatal("Reference reply was not decrypted")
			}
			replay := request("receive", string(outgoing[0]))
			if replay.Body != nil {
				t.Fatal("Replay must not display plaintext")
			}
			altered := []byte(outgoing[0])
			altered[len(altered)-10] ^= 1
			if response := request("receive", string(altered)); response.Body != nil {
				t.Fatal("Tampered message exposed plaintext")
			}
			if response := request("receive", "ordinary plaintext"); response.Error == "" || response.Body != nil {
				t.Fatal("Do not label plaintext as OTR")
			}
			r = base
			r.Operation = "status"
			r.Peer = "bob@example.org/OtherDevice"
			if invoke(t, r).Error == "" {
				t.Fatal("Do not reuse a session for another resource")
			}
			r = base
			r.Operation = "status"
			r.Account = "other@example.org"
			if invoke(t, r).Error == "" {
				t.Fatal("Do not reuse another account's session")
			}
			requireOK(t, request("end", ""))
			if response := request("send", "after end"); response.Error == "" || len(response.Messages) > 0 {
				t.Fatal("No plaintext fallback after ending")
			}
			r = base
			r.Operation = "open"
			r.Key = aliceKey.Key
			requireOK(t, invoke(t, r))
			r.Operation = "reset"
			requireOK(t, invoke(t, r))
			if request("status", "").Error == "" {
				t.Fatal("Disconnect must destroy all sessions for this account")
			}
		})
	}
}
func TestInvalidInputAndFragmentBounds(t *testing.T) {
	for _, input := range []string{"{", strings.Repeat("x", MaxRequest+1)} {
		var out Response
		if json.Unmarshal(Execute([]byte(input)), &out) != nil || out.Error == "" {
			t.Fatal("Invalid request was accepted")
		}
	}
	for _, wire := range []string{"plaintext", "?OTR,1,65000,x,", "?OTR|11111111|22222222,1,65000,x,", "?OTR,2,1,x,", "?OTR:\x00", strings.Repeat("x", 128*1024+1)} {
		if validWire(wire) {
			t.Fatalf("Invalid wire accepted: %.60q", wire)
		}
	}
	for _, wire := range []string{"?OTRv23?", "?OTR:AAED.", "?OTR,1,2,abc,", "?OTR|11111111|22222222,1,2,abc,"} {
		if !validWire(wire) {
			t.Fatal("Valid envelope refused")
		}
	}
	identity := requireOK(t, invoke(t, Request{Operation: "identity", Account: "limit@example.org"}))
	for _, peer := range []string{"peer@example.org", "peer@example.org/", "peer@example.org/x\n", "peer"} {
		r := invoke(t, Request{Operation: "open", Account: "limit@example.org", Peer: peer, Epoch: "run", Key: identity.Key})
		if r.Error == "" {
			t.Fatal("A full resource is mandatory")
		}
	}
	if out := invoke(t, Request{Operation: "identityInfo", Account: "limit@example.org", Key: []byte("invalid")}); out.Error == "" {
		t.Fatal("Corrupt key accepted")
	}
}

func TestSMPBindsOnlyTheAuthenticatedIdentity(t *testing.T) {
	alice := "smp-alice@example.org"
	bob := "smp-bob@example.org"
	a := requireOK(t, invoke(t, Request{Operation: "identity", Account: alice}))
	b := requireOK(t, invoke(t, Request{Operation: "identity", Account: bob}))
	call := func(left bool, operation, message string, secret []byte) Response {
		account, peer, key := alice, bob, b.Key
		if left {
			key = a.Key
		} else {
			account, peer = bob, alice
		}
		r := Request{Operation: operation, Account: account, Peer: peer + "/fixture", Epoch: "smp-test", Message: message, Secret: secret}
		if operation == "open" {
			r.Key = key
		}
		return requireOK(t, invoke(t, r))
	}
	drive := func(left bool, messages []string) {
		type frame struct {
			left bool
			body string
		}
		var queue []frame
		for _, message := range messages {
			queue = append(queue, frame{!left, message})
		}
		for n := 0; len(queue) > 0; n++ {
			if n > 80 {
				t.Fatal("SMP loop")
			}
			item := queue[0]
			queue = queue[1:]
			out := call(item.left, "receive", item.body, nil)
			for _, message := range out.Messages {
				queue = append(queue, frame{!item.left, message})
			}
		}
	}
	call(true, "open", "", nil)
	call(false, "open", "", nil)
	drive(true, call(true, "query", "", nil).Messages)
	drive(true, call(true, "authenticate", "", []byte("shared fixture secret")).Messages)
	if call(false, "status", "", nil).SMP != "answer" {
		t.Fatal("SMP must ask the other user")
	}
	drive(false, call(false, "answer", "", []byte("shared fixture secret")).Messages)
	for _, left := range []bool{true, false} {
		state := call(left, "status", "", nil)
		if state.SMP != "verified" || state.SMPFingerprint != state.PeerFingerprint {
			t.Fatal("Authentication is not bound to the peer fingerprint")
		}
	}
	call(true, "end", "", nil)
	call(false, "end", "", nil)
	b = requireOK(t, invoke(t, Request{Operation: "identity", Account: bob}))
	call(true, "open", "", nil)
	call(false, "open", "", nil)
	drive(true, call(true, "query", "", nil).Messages)
	if state := call(true, "status", "", nil); state.SMP == "verified" || state.SMPFingerprint != "" {
		t.Fatal("A previous shared-secret result authenticated a changed identity")
	}
	requireOK(t, invoke(t, Request{Operation: "reset", Account: alice}))
	requireOK(t, invoke(t, Request{Operation: "reset", Account: bob}))
}

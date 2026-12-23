// Package otr binds the pinned OTRv2/v3 implementation to Blabber's native bridge.
// Session state exists only in this process and is scoped to account, XMPP epoch
// and peer FULL JID. Only long-term identity bytes leave the engine for Keychain.
package otr

import (
	"crypto/rand"
	"encoding/hex"
	"encoding/json"
	"errors"
	"fmt"
	"strings"
	"sync"
	"unicode/utf8"

	"github.com/coyim/otr3"
)

const MaxRequest = 256 * 1024
const MaxText = 32 * 1024

type Request struct {
	Operation string `json:"operation"`
	Account   string `json:"account"`
	Peer      string `json:"peer"`
	Epoch     string `json:"epoch"`
	Key       []byte `json:"key,omitempty"`
	Message   string `json:"message,omitempty"`
	Question  string `json:"question,omitempty"`
	Secret    []byte `json:"secret,omitempty"`
	Version   int    `json:"version,omitempty"`
}
type Response struct {
	Error           string   `json:"error,omitempty"`
	Key             []byte   `json:"key,omitempty"`
	OwnFingerprint  string   `json:"ownFingerprint,omitempty"`
	PeerFingerprint string   `json:"peerFingerprint,omitempty"`
	Secure          bool     `json:"secure"`
	Messages        []string `json:"messages,omitempty"`
	Body            *string  `json:"body,omitempty"`
	SMP             string   `json:"smp,omitempty"`
	SMPFingerprint  string   `json:"smpFingerprint,omitempty"`
	Question        string   `json:"question,omitempty"`
}
type sessionKey struct{ account, peer, epoch string }
type session struct {
	conversation   *otr3.Conversation
	smp            string
	smpFingerprint string
	unencrypted    bool
	question       string
}

func (s *session) HandleSMPEvent(event otr3.SMPEvent, _ int, question string) {
	switch event {
	case otr3.SMPEventAskForAnswer, otr3.SMPEventAskForSecret:
		s.smp = "answer"
		s.question = question
	case otr3.SMPEventSuccess:
		s.smp = "verified"
		if peer := s.conversation.GetTheirKey(); peer != nil {
			s.smpFingerprint = hex.EncodeToString(peer.Fingerprint())
		}
		s.question = ""
	case otr3.SMPEventFailure, otr3.SMPEventError, otr3.SMPEventCheated:
		s.smp = "failed"
		s.question = ""
	case otr3.SMPEventAbort:
		s.smp = "cancelled"
		s.question = ""
	case otr3.SMPEventInProgress:
		s.smp = "checking"
	}
}

func (s *session) HandleMessageEvent(event otr3.MessageEvent, _ []byte, _ error, _ ...interface{}) {
	if event == otr3.MessageEventReceivedMessageUnencrypted {
		s.unencrypted = true
	}
}

func (s *session) HandleSecurityEvent(event otr3.SecurityEvent) {
	// A previous SMP result must never authenticate a newly negotiated identity.
	s.smp = ""
	s.smpFingerprint = ""
	s.question = ""
}

var mu sync.Mutex
var sessions = map[sessionKey]*session{}

func Execute(input []byte) (output []byte) {
	mu.Lock()
	defer mu.Unlock()
	var request Request
	key := sessionKey{}
	defer func() {
		clear(request.Key)
		clear(request.Secret)
		if recover() != nil {
			// Malformed remote data must not crash the app or leave a usable session.
			delete(sessions, key)
			output, _ = json.Marshal(Response{Error: "OTR operation failed"})
		}
	}()
	if len(input) > MaxRequest || json.Unmarshal(input, &request) != nil {
		output, _ = json.Marshal(Response{Error: "Invalid OTR request"})
		return
	}
	key = sessionKey{request.Account, request.Peer, request.Epoch}
	response, err := execute(request, key)
	if err != nil {
		response.Error = err.Error()
	}
	output, _ = json.Marshal(response)
	clear(response.Key)
	return
}
func validAccount(account string) bool {
	return len(account) > 2 && len(account) <= 1024 && strings.Contains(account, "@") && !strings.ContainsAny(account, "/\x00\r\n")
}
func validPeer(peer string) bool {
	parts := strings.SplitN(peer, "/", 2)
	return len(parts) == 2 && validAccount(parts[0]) && parts[1] != "" && len(peer) <= 2048 && !strings.ContainsAny(peer, "\x00\r\n")
}
func execute(r Request, key sessionKey) (response Response, err error) {
	if !validAccount(r.Account) {
		return response, errors.New("Invalid OTR account")
	}
	if r.Operation == "identity" {
		var private otr3.DSAPrivateKey
		if err = private.Generate(rand.Reader); err != nil {
			return response, errors.New("Could not generate OTR identity")
		}
		response.Key = private.Serialize()
		response.OwnFingerprint = hex.EncodeToString(private.PublicKey().Fingerprint())
		return
	}
	if r.Operation == "identityInfo" {
		private, e := parseKey(r.Key)
		if e != nil {
			return response, e
		}
		response.OwnFingerprint = hex.EncodeToString(private.PublicKey().Fingerprint())
		return
	}
	if r.Operation == "reset" {
		for k, s := range sessions {
			if k.account == r.Account {
				_, _ = s.conversation.End()
				delete(sessions, k)
			}
		}
		return
	}
	if !validPeer(r.Peer) || len(r.Epoch) == 0 || len(r.Epoch) > 128 {
		return response, errors.New("An OTR session requires a full peer JID and XMPP connection epoch")
	}
	s := sessions[key]
	if r.Operation == "open" {
		if s != nil {
			return snapshot(s), nil
		}
		if len(sessions) >= 64 {
			return response, errors.New("End an existing OTR session first")
		}
		private, e := parseKey(r.Key)
		if e != nil {
			return response, e
		}
		c := &otr3.Conversation{Rand: rand.Reader}
		c.Policies.AllowV3()
		if r.Version != 3 {
			c.Policies.AllowV2()
		}
		c.Policies.RequireEncryption()
		c.SetOurKeys([]otr3.PrivateKey{private})
		if c.InitializeInstanceTag(0) == 0 {
			return response, errors.New("Could not initialize OTR instance")
		}
		c.SetFragmentSize(4096)
		s = &session{conversation: c}
		c.SetSMPEventHandler(s)
		c.SetSecurityEventHandler(s)
		c.SetMessageEventHandler(s)
		sessions[key] = s
		return snapshot(s), nil
	}
	if s == nil {
		return response, errors.New("Start a new OTR session")
	}
	defer s.conversation.ForgetPendingPlaintext()
	var outgoing []otr3.ValidMessage
	switch r.Operation {
	case "status":
	case "query":
		outgoing = []otr3.ValidMessage{s.conversation.QueryMessage()}
	case "receive":
		if !validWire(r.Message) {
			return snapshot(s), errors.New("Invalid or oversized OTR frame")
		}
		s.unencrypted = false
		var plain otr3.MessagePlaintext
		plain, outgoing, err = s.conversation.Receive(otr3.ValidMessage(r.Message))
		if s.unencrypted {
			clear(plain)
			return snapshot(s), errors.New("OTR rejected unauthenticated plaintext")
		}
		if plain != nil && err == nil {
			if len(plain) > MaxText || !utf8.Valid(plain) {
				clear(plain)
				return snapshot(s), errors.New("Invalid OTR plaintext")
			}
			text := string(plain)
			clear(plain)
			response.Body = &text
		}
	case "send":
		// Never let the library queue a user's plaintext or return it as a fallback.
		if !s.conversation.IsEncrypted() {
			return snapshot(s), errors.New("OTR session is not encrypted")
		}
		if len(r.Message) > MaxText || !utf8.ValidString(r.Message) || strings.ContainsRune(r.Message, 0) {
			return snapshot(s), errors.New("Invalid or oversized OTR message")
		}
		outgoing, err = s.conversation.Send(otr3.ValidMessage(r.Message))
	case "authenticate", "answer":
		if !s.conversation.IsEncrypted() || len(r.Secret) == 0 || len(r.Secret) > 1024 || len(r.Question) > 1024 {
			return snapshot(s), errors.New("OTR authentication requires an encrypted session and a shared secret")
		}
		s.smp = "checking"
		if r.Operation == "authenticate" {
			outgoing, err = s.conversation.StartAuthenticate(r.Question, r.Secret)
		} else {
			outgoing, err = s.conversation.ProvideAuthenticationSecret(r.Secret)
		}
	case "abort":
		outgoing, err = s.conversation.AbortAuthentication()
	case "end":
		outgoing, err = s.conversation.End()
		delete(sessions, key)
	default:
		return snapshot(s), errors.New("Unknown OTR operation")
	}
	body := response.Body
	response = snapshot(s)
	response.Body = body
	if err != nil {
		response.Body = nil
		return response, errors.New("The OTR message could not be processed")
	}
	for _, wire := range outgoing {
		if !validWire(string(wire)) {
			return snapshot(s), errors.New("OTR refused a non-protocol output")
		}
		response.Messages = append(response.Messages, string(wire))
	}
	return
}
func parseKey(data []byte) (otr3.PrivateKey, error) {
	if len(data) == 0 || len(data) > 4096 {
		return nil, errors.New("OTR identity is unavailable")
	}
	remaining, ok, key := otr3.ParsePrivateKey(data)
	if !ok || len(remaining) != 0 || key == nil {
		return nil, errors.New("OTR identity is invalid")
	}
	return key, nil
}
func snapshot(s *session) Response {
	r := Response{Secure: s.conversation.IsEncrypted(), SMP: s.smp, Question: s.question, SMPFingerprint: s.smpFingerprint}
	keys := s.conversation.GetOurKeys()
	if len(keys) > 0 {
		r.OwnFingerprint = hex.EncodeToString(keys[0].PublicKey().Fingerprint())
	}
	if peer := s.conversation.GetTheirKey(); peer != nil {
		r.PeerFingerprint = hex.EncodeToString(peer.Fingerprint())
	}
	return r
}
func validWire(wire string) bool {
	if len(wire) == 0 || len(wire) > 128*1024 || strings.ContainsRune(wire, 0) || !utf8.ValidString(wire) {
		return false
	}
	if strings.HasPrefix(wire, "?OTR,") || strings.HasPrefix(wire, "?OTR|") {
		// Bound the library's reassembly allocation before accepting a fragment.
		parts := strings.Split(wire, ",")
		offset := 1
		if len(parts) < 5 {
			return false
		}
		var index, count int
		if _, e := fmt.Sscanf(parts[offset], "%d", &index); e != nil {
			return false
		}
		if _, e := fmt.Sscanf(parts[offset+1], "%d", &count); e != nil {
			return false
		}
		return index >= 1 && count >= index && count <= 64 && len(wire) <= 8192
	}
	return strings.HasPrefix(wire, "?OTR:") || strings.HasPrefix(wire, "?OTRv") || strings.HasPrefix(wire, "?OTR?") || strings.HasPrefix(wire, "?OTR Error:")
}

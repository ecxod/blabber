package otr

import (
	"bufio"
	"context"
	"fmt"
	"os"
	"os/exec"
	"strings"
	"testing"
	"time"
)

func TestLibOTRInterop(t *testing.T) {
	helper := os.Getenv("BLABBER_LIBOTR_HELPER")
	if helper == "" {
		t.Skip("Independent libotr peer is mandatory in the dedicated CI interoperability job")
	}
	for _, version := range []string{"2", "3"} {
		t.Run(version, func(t *testing.T) {
			ctx, cancel := context.WithTimeout(context.Background(), 25*time.Second)
			defer cancel()
			command := exec.CommandContext(ctx, helper, version)
			command.Stderr = os.Stderr
			input, err := command.StdinPipe()
			if err != nil {
				t.Fatal(err)
			}
			output, err := command.StdoutPipe()
			if err != nil {
				t.Fatal(err)
			}
			if err = command.Start(); err != nil {
				t.Fatal(err)
			}
			defer func() { input.Close(); _ = command.Process.Kill(); _ = command.Wait() }()
			account := "libotr-fixture-" + version + "@example.org"
			identity := requireOK(t, invoke(t, Request{Operation: "identity", Account: account}))
			base := Request{Account: account, Peer: "reference@example.org/libotr", Epoch: "pipe-interoperability"}
			call := func(operation, message string) Response {
				r := base
				r.Operation = operation
				r.Message = message
				if operation == "open" {
					r.Key = identity.Key
				}
				return requireOK(t, invoke(t, r))
			}
			write := func(frames []string) {
				for _, frame := range frames {
					if _, e := fmt.Fprintln(input, frame); e != nil {
						t.Fatal(e)
					}
				}
			}
			reader := bufio.NewScanner(output)
			reader.Buffer(make([]byte, 4096), 256*1024)
			call("open", "")
			write(call("query", "").Messages)
			for n := 0; n < 32; n++ {
				if !reader.Scan() {
					t.Fatalf("libotr stopped during handshake: %v", reader.Err())
				}
				out := call("receive", reader.Text())
				write(out.Messages)
				if out.Secure {
					break
				}
			}
			if !call("status", "").Secure {
				t.Fatal("Independent libotr handshake did not finish")
			}
			text := strings.Repeat("Grüße <b>OTR</b> 🐦 ", 350)
			write(call("send", text).Messages)
			var plain string
			for n := 0; n < 64; n++ {
				if !reader.Scan() {
					t.Fatal("No libotr encrypted echo")
				}
				out := call("receive", reader.Text())
				write(out.Messages)
				if out.Body != nil {
					plain = *out.Body
					break
				}
			}
			if plain != "echo:"+text {
				t.Fatal("Independent libotr did not recover and encrypt the same text")
			}
			call("end", "")
			requireOK(t, invoke(t, Request{Operation: "reset", Account: account}))
		})
	}
}

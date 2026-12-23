module xmpp.de/blabber/otrandroid

go 1.26.0

toolchain go1.27.5

require github.com/coyim/otr3 v0.0.0-20260317173733-2db8f2c31b07

require (
	github.com/awnumar/memcall v0.5.0 // indirect
	github.com/coyim/constbn v0.0.0-20251201142907-b19b950d1e1c // indirect
	golang.org/x/sys v0.35.0 // indirect
)

replace github.com/coyim/otr3 => ./third_party/otr3

package main

/*
#include <stdlib.h>
#include <string.h>
*/
import "C"
import (
    "unsafe"
    "xmpp.de/blabber/otrandroid/internal/otr"
)

//export BlabberOTRExecute
func BlabberOTRExecute(input *C.char, length C.int) *C.char {
    if input == nil || length < 0 || length > otr.MaxRequest {
        return C.CString(`{"error":"Invalid OTR input"}`)
    }
    request := C.GoBytes(unsafe.Pointer(input), length)
    defer clear(request)
    response := otr.Execute(request)
    defer clear(response)
    return C.CString(string(response))
}

//export BlabberOTRFree
func BlabberOTRFree(pointer *C.char) {
    if pointer != nil {
        C.memset(unsafe.Pointer(pointer), 0, C.strlen(pointer))
        C.free(unsafe.Pointer(pointer))
    }
}
func main() {}

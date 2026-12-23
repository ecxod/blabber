package eu.siacs.conversations.crypto.otr;

import java.io.IOException;

/** Small bounded JNI interface; shared protocol code is in Native/otr. */
public final class NativeOtr {
    private static final boolean AVAILABLE;
    static {
        boolean available;
        try { System.loadLibrary("blabber_otr"); available = true; }
        catch (UnsatisfiedLinkError error) { available = false; }
        AVAILABLE = available;
    }
    private NativeOtr() {}
    public static boolean available() { return AVAILABLE; }
    private static native byte[] process(byte[] input);
    public static byte[] execute(byte[] input) throws IOException {
        if (!AVAILABLE) throw new IOException("The OTR library is unavailable on this device.");
        if (input == null || input.length > 256 * 1024) throw new IOException("OTR input is too large.");
        byte[] response = process(input);
        if (response == null || response.length > 512 * 1024) throw new IOException("OTR operation failed.");
        return response;
    }
}

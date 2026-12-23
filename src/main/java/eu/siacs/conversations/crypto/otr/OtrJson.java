package eu.siacs.conversations.crypto.otr;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import org.json.JSONObject;

final class OtrJson {
    private OtrJson() {}
    static JSONObject call(JSONObject request) throws IOException {
        byte[] input = request.toString().getBytes(StandardCharsets.UTF_8);
        byte[] output = null;
        try {
            output = NativeOtr.execute(input);
            JSONObject result = new JSONObject(new String(output, StandardCharsets.UTF_8));
            String error = result.optString("error", "");
            if (!error.isEmpty()) throw new IOException(error);
            return result;
        } catch (IOException error) { throw error; }
        catch (Exception error) { throw new IOException("Invalid OTR response.", error); }
        finally {
            request.remove("key"); request.remove("secret");
            Arrays.fill(input, (byte)0);
            if (output != null) Arrays.fill(output, (byte)0);
        }
    }
}

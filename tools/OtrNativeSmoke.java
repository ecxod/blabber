import eu.siacs.conversations.crypto.otr.NativeOtr;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Host JVM -> the real JNI bridge -> the same OTR engine as the Android APK. */
public final class OtrNativeSmoke {
    static String field(String json,String name) {
        Matcher match=Pattern.compile("\\\""+name+"\\\"\\s*:\\s*\\\"([^\\\"]*)\\\"").matcher(json);
        return match.find()?match.group(1):null;
    }
    static String quoted(String value) {return "\""+value.replace("\\","\\\\").replace("\"","\\\"").replace("\n","\\n")+"\"";}
    static String call(String json,boolean errorAllowed) throws Exception {
        byte[] request=json.getBytes(StandardCharsets.UTF_8);
        byte[] output=NativeOtr.execute(request);java.util.Arrays.fill(request,(byte)0);
        String result=new String(output,StandardCharsets.UTF_8);java.util.Arrays.fill(output,(byte)0);
        if(!errorAllowed && field(result,"error")!=null)throw new AssertionError(field(result,"error"));
        return result;
    }
    static List<String> messages(String json) {
        List<String> result=new ArrayList<>();
        Matcher list=Pattern.compile("\\\"messages\\\":\\[(.*?)\\]").matcher(json);
        if(list.find()) {
            Matcher values=Pattern.compile("\\\"([^\\\"]*)\\\"").matcher(list.group(1));
            while(values.find())result.add(values.group(1));
        }
        return result;
    }
    static String operation(boolean alice,String operation,String message) {
        String account=alice?"alice@example.org":"bob@example.org";
        String peer=alice?"bob@example.org/Desktop":"alice@example.org/Android";
        return "{\"operation\":"+quoted(operation)+",\"account\":"+quoted(account)+",\"peer\":"+quoted(peer)+",\"epoch\":\"jni-test\""+(message==null?"":",\"message\":"+quoted(message))+"}";
    }
    static String key(boolean alice) throws Exception {
        return field(call("{\"operation\":\"identity\",\"account\":\""+(alice?"alice":"bob")+"@example.org\"}",false),"key");
    }
    static void open(boolean alice,String key) throws Exception {
        String request=operation(alice,"open",null);
        call(request.substring(0,request.length()-1)+",\"key\":"+quoted(key)+"}",false);
    }
    static final class Frame {boolean targetAlice;String text;Frame(boolean alice,String text){targetAlice=alice;this.text=text;}}
    static String exchange(boolean senderAlice,String response) throws Exception {
        ArrayDeque<Frame> queue=new ArrayDeque<>();
        for(String text:messages(response))queue.add(new Frame(!senderAlice,text));
        int frames=0;String body=null;
        while(!queue.isEmpty()) {
            if(++frames>512)throw new AssertionError("OTR exchange did not finish");
            Frame frame=queue.poll();
            String decoded=call(operation(frame.targetAlice,"receive",frame.text),false);
            if(field(decoded,"body")!=null)body=field(decoded,"body");
            for(String text:messages(decoded))queue.add(new Frame(!frame.targetAlice,text));
        }
        return body;
    }
    public static void main(String[] args) throws Exception {
        if(!NativeOtr.available())throw new AssertionError("JNI library unavailable");
        open(true,key(true));open(false,key(false));
        String early=call(operation(true,"send","NEVER_RELEASE_PLAINTEXT"),true);
        if(field(early,"error")==null || !messages(early).isEmpty() || early.contains("NEVER_RELEASE_PLAINTEXT"))throw new AssertionError("Unsecured send released plaintext");
        exchange(true,call(operation(true,"query",null),false));
        for(boolean alice:new boolean[]{true,false}) {
            String status=call(operation(alice,"status",null),false);
            if(!status.contains("\"secure\":true") || field(status,"peerFingerprint")==null)throw new AssertionError("OTR handshake failed");
        }
        String text="Hello from JNI · Grüße";
        if(!text.equals(exchange(true,call(operation(true,"send",text),false))))throw new AssertionError("JNI text did not round-trip");
        StringBuilder large=new StringBuilder();for(int i=0;i<12000;i++)large.append('x');
        if(!large.toString().equals(exchange(false,call(operation(false,"send",large.toString()),false))))throw new AssertionError("OTR fragmentation failed");
        String wrong=call(operation(true,"status",null).replace("jni-test","wrong-epoch"),true);
        if(field(wrong,"error")==null)throw new AssertionError("OTR session crossed connection epochs");
        call(operation(true,"end",null),false);
        String ended=call(operation(true,"send","NEVER_RELEASE_AFTER_END"),true);
        if(field(ended,"error")==null || !messages(ended).isEmpty() || ended.contains("NEVER_RELEASE_AFTER_END"))throw new AssertionError("Ended session released plaintext");
        System.out.println("JNI OTR: handshake, Unicode, bidirectional text, fragmentation, epochs and plaintext guards PASS");
    }
}

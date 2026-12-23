package de.xmpp.blabber.tests;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.database.sqlite.SQLiteDatabase;
import android.os.Bundle;
import android.preference.PreferenceManager;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.json.JSONObject;

/** SDK-only probe: the same test APK can run against the old and new Java packages. */
public final class NamespaceMigrationInstrumentation extends Instrumentation {
    private static final String JID="namespace-probe@blabber-probe.invalid";
    private static final String PEER="namespace-peer@blabber-probe.invalid";
    private static final String PREF="namespace_migration_probe";
    private Bundle arguments;
    private Context context;
    private File fixture;
    private Class<?> accounts,jids,conversations,messages;
    private Object backend;
    private String prefix;
    @Override public void onCreate(Bundle args){super.onCreate(args);arguments=args;start();}
    @Override public void onStart() {
        Bundle result=new Bundle();
        try {
            context=getTargetContext();
            require("de.xmpp.blabber.crypto".equals(context.getPackageName()),"Only the separate Crypto Preview is permitted");
            prefix=arguments.getString("namespace","de.xmpp.blabber");
            require(prefix.equals("de.xmpp.blabber")||prefix.equals("eu.siacs.conversations"),"Unexpected namespace");
            fixture=new File(context.getFilesDir(),"namespace-migration-probe.json");
            accounts=load("entities.Account");jids=load("xmpp.Jid");conversations=load("entities.Conversation");messages=load("entities.Message");
            backend=load("persistance.DatabaseBackend").getMethod("getInstance",Context.class).invoke(null,context);
            String phase=arguments.getString("phase");
            if("seed".equals(phase))seed();else if("verify".equals(phase))verify();else if("cleanup".equals(phase))cleanup();else throw new IllegalArgumentException("Unknown phase");
            result.putBoolean("ok",true);result.putString("phase",phase);result.putString("namespace",prefix);
            finish(Activity.RESULT_OK,result);
        }catch(Throwable failure) {
            result.putBoolean("ok",false);result.putString("error",failure.toString());
            failure.printStackTrace();finish(Activity.RESULT_CANCELED,result);
        }
    }
    private Class<?> load(String name)throws Exception{return Class.forName(prefix+"."+name,true,context.getClassLoader());}
    private Object jid(String value)throws Exception {
        try{return jids.getMethod("of",CharSequence.class).invoke(null,value);}
        catch(NoSuchMethodException desugared) {
            Class<?> companion=Class.forName(prefix+".xmpp.Jid$-CC",true,context.getClassLoader());
            return companion.getMethod("of",CharSequence.class).invoke(null,value);
        }
    }
    @SuppressWarnings("unchecked") private List<Object> storedAccounts()throws Exception{return (List<Object>)backend.getClass().getMethod("getAccounts").invoke(backend);}
    private String uuid(Object value)throws Exception{return (String)value.getClass().getMethod("getUuid").invoke(value);}
    private void seed()throws Exception {
        require(!fixture.exists(),"Migration fixture already exists");
        require(storedAccounts().isEmpty(),"Preview contains profiles; refusing to seed alongside existing data");
        Object account=accounts.getConstructor(jids,String.class).newInstance(jid(JID),"synthetic-unused-password");
        accounts.getMethod("setOption",int.class,boolean.class).invoke(account,accounts.getField("OPTION_DISABLED").getInt(null),true);
        PackageInfo installed=context.getPackageManager().getPackageInfo(context.getPackageName(),0);
        String marker=UUID.randomUUID().toString();
        JSONObject record=new JSONObject().put("account",uuid(account)).put("marker",marker)
                .put("uid",context.getApplicationInfo().uid).put("firstInstallTime",installed.firstInstallTime).put("oldVersionCode",installed.versionCode)
                .put("body","Namespace migration ✓ Grüße ș 漢字 "+marker);
        save(record);
        backend.getClass().getMethod("createAccount",accounts).invoke(backend,account);
        Object conversation=conversations.getConstructor(String.class,accounts,jids,int.class).newInstance("Namespace migration probe",account,jid(PEER),conversations.getField("MODE_SINGLE").getInt(null));
        backend.getClass().getMethod("createConversation",conversations).invoke(backend,conversation);
        record.put("conversation",uuid(conversation));save(record);
        Object message=messages.getConstructor(load("entities.Conversational"),String.class,int.class,int.class)
                .newInstance(conversation,record.getString("body"),messages.getField("ENCRYPTION_NONE").getInt(null),messages.getField("STATUS_SEND").getInt(null));
        backend.getClass().getMethod("createMessage",messages).invoke(backend,message);
        record.put("message",uuid(message));record.put("identitySha256",identityHash(account));
        require(PreferenceManager.getDefaultSharedPreferences(context).edit().putString(PREF,marker).commit(),"Could not store preference fixture");
        save(record);
    }
    private Object account(JSONObject record)throws Exception {
        for(Object account:storedAccounts())if(uuid(account).equals(record.getString("account"))) {
            require(JID.equals(jids.getMethod("asBareJid").invoke(accounts.getMethod("getJid").invoke(account)).toString()),"Fixture profile identity mismatch");return account;
        }
        return null;
    }
    @SuppressWarnings("unchecked") private void verify()throws Exception {
        JSONObject record=read();Object account=account(record);require(account!=null,"Profile did not survive update");
        require((Boolean)accounts.getMethod("isOptionSet",int.class).invoke(account,accounts.getField("OPTION_DISABLED").getInt(null)),"Synthetic profile must remain disabled");
        PackageInfo installed=context.getPackageManager().getPackageInfo(context.getPackageName(),0);
        require(installed.versionCode>record.getInt("oldVersionCode"),"App has not been updated");
        require(context.getApplicationInfo().uid==record.getInt("uid"),"App UID changed");
        require(installed.firstInstallTime==record.getLong("firstInstallTime"),"Application was reinstalled");
        require(record.getString("marker").equals(PreferenceManager.getDefaultSharedPreferences(context).getString(PREF,null)),"Preferences changed");
        Object conversation=backend.getClass().getMethod("findConversation",accounts,jids).invoke(backend,account,jid(PEER));
        require(conversation!=null&&uuid(conversation).equals(record.getString("conversation")),"Conversation changed");
        List<Object> history=(List<Object>)backend.getClass().getMethod("getMessages",conversations,int.class).invoke(backend,conversation,100);
        boolean found=false;
        for(Object message:history)if(uuid(message).equals(record.getString("message")))found=record.getString("body").equals(messages.getMethod("getBody").invoke(message));
        require(found,"Unicode message history changed");
        require(record.getString("identitySha256").equals(identityHash(account)),"Keystore-wrapped OTR identity changed");
        String legacy="eu.siacs.conversations.ui.ConversationsActivity";
        android.content.pm.ActivityInfo alias=context.getPackageManager().getActivityInfo(new android.content.ComponentName(context.getPackageName(),legacy),0);
        require("de.xmpp.blabber.ui.ConversationsActivity".equals(alias.targetActivity),"Old notification component cannot reach new activity");
        context.getPackageManager().getActivityInfo(new android.content.ComponentName(context.getPackageName(),"de.xmpp.blabber.ui.ImportBackupActivity"),0);
    }
    private String identityHash(Object account)throws Exception {
        Class<?> storeClass=load("crypto.otr.OtrIdentityStore");Constructor<?> constructor=storeClass.getDeclaredConstructor(Context.class);constructor.setAccessible(true);
        Object store=constructor.newInstance(context);Method identity=storeClass.getDeclaredMethod("identity",accounts);identity.setAccessible(true);
        byte[] key=(byte[])identity.invoke(store,account);
        try {
            byte[] digest=MessageDigest.getInstance("SHA-256").digest(key);StringBuilder text=new StringBuilder();
            for(byte value:digest)text.append(String.format(java.util.Locale.US,"%02x",value&255));return text.toString();
        }finally{Arrays.fill(key,(byte)0);}
    }
    private void cleanup()throws Exception {
        if(!fixture.exists())return;
        JSONObject record=read();Object account=account(record);
        if(account!=null) {
            Class<?> type=load("crypto.otr.OtrIdentityStore");Constructor<?> constructor=type.getDeclaredConstructor(Context.class);constructor.setAccessible(true);
            Method forget=type.getDeclaredMethod("forget",accounts);forget.setAccessible(true);forget.invoke(constructor.newInstance(context),account);
            SQLiteDatabase database=(SQLiteDatabase)backend.getClass().getMethod("getWritableDatabase").invoke(backend);
            String conversation=record.optString("conversation","");
            database.delete((String)messages.getField("TABLENAME").get(null),(String)messages.getField("CONVERSATION").get(null)+"=?",new String[]{conversation});
            database.delete((String)conversations.getField("TABLENAME").get(null),(String)conversations.getField("UUID").get(null)+"=?",new String[]{conversation});
            backend.getClass().getMethod("deleteAccount",accounts).invoke(backend,account);
        }
        require(PreferenceManager.getDefaultSharedPreferences(context).edit().remove(PREF).commit(),"Could not remove preference fixture");
        require(fixture.delete(),"Could not remove fixture record");
    }
    private JSONObject read()throws Exception {
        byte[] bytes=new byte[(int)fixture.length()];
        try(FileInputStream input=new FileInputStream(fixture)){new java.io.DataInputStream(input).readFully(bytes);}
        return new JSONObject(new String(bytes,StandardCharsets.UTF_8));
    }
    private void save(JSONObject record)throws Exception {
        try(FileOutputStream output=new FileOutputStream(fixture)){output.write(record.toString().getBytes(StandardCharsets.UTF_8));output.getFD().sync();}
    }
    private static void require(boolean value,String message){if(!value)throw new IllegalStateException(message);}
}

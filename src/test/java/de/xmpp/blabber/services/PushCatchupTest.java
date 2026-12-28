package de.xmpp.blabber.services;

import static org.junit.Assert.*;
import java.util.Collections;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import de.xmpp.blabber.xml.Element;
import de.xmpp.blabber.xml.Namespace;
import de.xmpp.blabber.xmpp.Jid;
import de.xmpp.blabber.xmpp.forms.Data;
import de.xmpp.blabber.xmpp.stanzas.IqPacket;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={23,36},application=android.app.Application.class)
public class PushCatchupTest {
    final long now=1_800_000_000_000L;
    final Jid own=Jid.of("own@example.invalid/mobile"),peer=Jid.of("peer@example.invalid/phone");
    Element event(String action) {
        Element e=new Element(action,Namespace.JINGLE_MESSAGE);e.setAttribute("id","fixture-session");
        if("propose".equals(action))e.addChild("description",Namespace.JINGLE_APPS_RTP).setAttribute("media","audio");
        return e;
    }
    void record(DeferredCallQueue queue,String action,boolean catchup,long timestamp) {
        queue.observe("account",own,peer,event(action),catchup,"remote","server",timestamp,now);
    }
    @Test public void aFreshProposalWaitsForArchiveCompletionAndIsDeliveredOnlyOnce() {
        DeferredCallQueue queue=new DeferredCallQueue();record(queue,"propose",true,now-2000);
        assertTrue(queue.take(Collections.emptySet(),now+2000).isEmpty());
        assertEquals(1,queue.take(Collections.singleton("account"),now+2000).size());
        assertTrue(queue.take(Collections.singleton("account"),now+3000).isEmpty());
    }
    @Test public void anyArchivedCancellationOrAcceptancePreventsAGhostCall() {
        for(String action:new String[]{"retract","reject","accept","proceed"}) {
            DeferredCallQueue queue=new DeferredCallQueue();record(queue,"propose",true,now-2000);record(queue,action,true,now-1000);
            assertTrue(action,queue.take(Collections.singleton("account"),now+2000).isEmpty());
            record(queue,"propose",true,now-2000);
            assertFalse(queue.hasPending(now+2000));
        }
    }
    @Test public void oldOrSelfProposalsNeverRingAndLiveDeliverySupersedesTheArchive() {
        DeferredCallQueue queue=new DeferredCallQueue();record(queue,"propose",true,now-31000);
        assertFalse(queue.hasPending(now));
        queue.observe("account",own,own,event("propose"),true,"r","s",now-1000,now);
        assertFalse(queue.hasPending(now));
        record(queue,"propose",true,now-1000);record(queue,"propose",false,now);
        assertFalse(queue.hasPending(now));
    }
    @Test public void ringingReceiptsDoNotCancelAnArchivedProposal() {
        DeferredCallQueue queue=new DeferredCallQueue();record(queue,"propose",true,now-2000);record(queue,"ringing",true,now-1000);
        assertEquals(1,queue.take(Collections.singleton("account"),now+2000).size());
    }
    @Test public void aCallThatExpiresDuringCatchupBecomesOnlyAMissedCall() {
        DeferredCallQueue queue=new DeferredCallQueue();record(queue,"propose",true,now-2000);
        assertTrue(queue.take(Collections.singleton("account"),now+31000).isEmpty());
        assertFalse(queue.hasPending(now+31000));
    }
    IqPacket form(boolean registered,String enabled,String nick) {
        IqPacket response=new IqPacket(IqPacket.TYPE.RESULT);
        Element query=response.addChild("query",MucOfflineRegistration.REGISTER);
        if(registered)query.addChild("registered");
        Data data=new Data();data.setAttribute("type","result");data.setFormType(MucOfflineRegistration.FORM);
        data.put(MucOfflineRegistration.OFFLINE,enabled);data.put("muc#register_roomnick",nick);query.addChild(data);return response;
    }
    @Test public void newRoomsRegisterTheActualNicknameForOfflineDelivery() {
        IqPacket submit=MucOfflineRegistration.submit(Jid.of("room@conference.example.invalid"),"Phone",form(false,"0",""));
        assertNotNull(submit);assertEquals(IqPacket.TYPE.SET,submit.getType());
        Data data=Data.parse(submit.findChild("query",MucOfflineRegistration.REGISTER).findChild("x",Namespace.DATA));
        assertEquals("Phone",data.getValue("muc#register_roomnick"));assertEquals("1",data.getValue(MucOfflineRegistration.OFFLINE));
    }
    @Test public void existingRoomOptOutsArePreservedAndAlreadyRegisteredRoomsDoNotGetWrittenAgain() {
        Jid room=Jid.of("room@conference.example.invalid");
        assertNull(MucOfflineRegistration.submit(room,"Phone",form(true,"0","Phone")));
        assertNull(MucOfflineRegistration.submit(room,"Phone",form(true,"1","Phone")));
        assertNotNull(MucOfflineRegistration.submit(room,"Phone",form(true,"1","OldNick")));
    }
    @Test public void roomsWithoutTheExtensionAreLeftUnchanged() {
        assertNull(MucOfflineRegistration.submit(Jid.of("room@conference.example.invalid"),"Phone",new IqPacket(IqPacket.TYPE.ERROR)));
        assertNull(MucOfflineRegistration.submit(Jid.of("room@conference.example.invalid"),"Phone",new IqPacket(IqPacket.TYPE.RESULT)));
    }
}

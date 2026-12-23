package de.xmpp.blabber.ui;

import static org.junit.Assert.*;
import android.app.Application;
import java.util.Arrays;
import java.util.List;
import de.xmpp.blabber.entities.CallHistoryEntry;
import de.xmpp.blabber.entities.CallHistoryGroups;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=23,application=Application.class)
public class CallHistoryGroupsTest {
    @Test public void resourceChangesShareAPersonButAccountsAndOtherPeopleStaySeparate() {
        CallHistoryEntry newest=new CallHistoryEntry("account-a","alice@example.invalid/phone",3000,true,"true:65000");
        CallHistoryEntry otherAccount=new CallHistoryEntry("account-b","alice@example.invalid",2000,false,"false:0");
        CallHistoryEntry earlier=new CallHistoryEntry("account-a","alice@example.invalid/desktop",1000,false,"true:4000");
        CallHistoryEntry otherPerson=new CallHistoryEntry("account-a","bob@example.invalid",500,true,"false:0");
        List<CallHistoryEntry> all=Arrays.asList(newest,otherAccount,earlier,otherPerson);
        assertEquals(Arrays.asList(newest,otherAccount,otherPerson),CallHistoryGroups.people(all));
        assertEquals(Arrays.asList(newest,earlier),CallHistoryGroups.forPerson(all,CallHistoryGroups.key(earlier)));
        assertEquals(Arrays.asList(otherAccount),CallHistoryGroups.forPerson(all,CallHistoryGroups.key(otherAccount)));
        assertTrue(CallHistoryGroups.forPerson(all,null).isEmpty());
    }
}

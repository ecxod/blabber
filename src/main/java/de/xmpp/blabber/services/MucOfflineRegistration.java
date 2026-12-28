package de.xmpp.blabber.services;

import de.xmpp.blabber.xml.Element;
import de.xmpp.blabber.xml.Namespace;
import de.xmpp.blabber.xmpp.Jid;
import de.xmpp.blabber.xmpp.forms.Data;
import de.xmpp.blabber.xmpp.stanzas.IqPacket;

/** Uses a room's advertised registration form and preserves existing explicit opt-outs. */
public final class MucOfflineRegistration {
    public static final String REGISTER="jabber:iq:register";
    public static final String FORM="http://jabber.org/protocol/muc#register";
    public static final String OFFLINE="{http://tigase.org/protocol/muc}offline";
    private MucOfflineRegistration() {}
    public static IqPacket submit(Jid room,String currentNick,IqPacket response) {
        if(response.getType()!=IqPacket.TYPE.RESULT || currentNick==null || currentNick.isEmpty())return null;
        Element query=response.findChild("query",REGISTER);
        Element x=query==null?null:query.findChild("x",Namespace.DATA);
        if(x==null)return null;
        Data values=Data.parse(x);
        String enabled=values.getValue(OFFLINE);
        if(!FORM.equals(values.getFormType()) || enabled==null)return null;
        boolean registered=query.hasChild("registered");
        if(registered && !("1".equals(enabled)||"true".equals(enabled)))return null;
        if(registered && currentNick.equals(values.getValue("muc#register_roomnick")))return null;
        IqPacket request=new IqPacket(IqPacket.TYPE.SET);request.setTo(room.asBareJid());
        Data form=new Data();form.setAttribute("type","submit");form.setFormType(FORM);
        form.put("muc#register_roomnick",currentNick);form.put(OFFLINE,"1");
        request.addChild("query",REGISTER).addChild(form);
        return request;
    }
}

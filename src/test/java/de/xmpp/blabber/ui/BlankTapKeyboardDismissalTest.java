package de.xmpp.blabber.ui;

import static org.junit.Assert.*;
import android.app.Activity;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ListView;
import android.widget.ArrayAdapter;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import de.xmpp.blabber.ui.util.BlankTapKeyboardDismissal;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={23,36},application=android.app.Application.class,qualifiers="en-w1200dp-h800dp-mdpi")
public class BlankTapKeyboardDismissalTest {
    public static class Host extends Activity {
        EditText editor,other;View blank;Button format;ListView list;
        void add(FrameLayout root,View view,int x,int y,int width,int height) {
            FrameLayout.LayoutParams params=new FrameLayout.LayoutParams(width,height);params.leftMargin=x;params.topMargin=y;root.addView(view,params);
        }
        @Override public void onCreate(Bundle state) {
            super.onCreate(state);FrameLayout root=new FrameLayout(this);
            editor=new EditText(this);editor.setText("Draft stays here");add(root,editor,0,0,300,80);
            other=new EditText(this);add(root,other,320,0,300,80);
            format=new Button(this);format.setText("Bold");add(root,format,0,100,200,80);
            blank=new View(this);add(root,blank,600,300,200,200);
            list=new ListView(this);list.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_list_item_1,new String[]{"Row"}));add(root,list,0,300,400,300);
            setContentView(root);editor.requestFocus();
        }
    }
    float[] point(View view) {int[] p=new int[2];view.getLocationOnScreen(p);return new float[]{p[0]+view.getWidth()/2f,p[1]+view.getHeight()/2f};}
    EditText event(BlankTapKeyboardDismissal taps,int action,float[] p,long time) {
        MotionEvent event=MotionEvent.obtain(100, time,action,p[0],p[1],0);
        try{return taps.onTouchEvent(event);}finally{event.recycle();}
    }
    EditText tap(BlankTapKeyboardDismissal taps,View target) {float[] p=point(target);event(taps,MotionEvent.ACTION_DOWN,p,100);return event(taps,MotionEvent.ACTION_UP,p,150);}
    @Test public void unusedBackgroundAndEmptyListSpaceDismissWithoutChangingTheDraft() {
        try(org.robolectric.android.controller.ActivityController<Host> c=Robolectric.buildActivity(Host.class).setup().visible().windowFocusChanged(true)) {
            Host host=c.get();host.editor.requestFocus();Shadows.shadowOf(host).setCurrentFocus(host.editor);BlankTapKeyboardDismissal taps=new BlankTapKeyboardDismissal(host);
            assertSame("Editor must hold focus",host.editor,host.getCurrentFocus());
            android.graphics.Rect visible=new android.graphics.Rect();
            assertTrue("Empty target must be on screen: "+host.getWindow().getDecorView().getWidth(),host.blank.getGlobalVisibleRect(visible));
            assertSame(host.editor,tap(taps,host.blank));
            float[] p=point(host.list);p[1]+=host.list.getHeight()/3f;
            event(taps,MotionEvent.ACTION_DOWN,p,100);assertSame(host.editor,event(taps,MotionEvent.ACTION_UP,p,150));
            assertEquals("Draft stays here",host.editor.getText().toString());
        }
    }
    @Test public void editorAndFormattingControlsKeepTheKeyboard() {
        try(org.robolectric.android.controller.ActivityController<Host> c=Robolectric.buildActivity(Host.class).setup().visible().windowFocusChanged(true)) {
            Host host=c.get();host.editor.requestFocus();Shadows.shadowOf(host).setCurrentFocus(host.editor);BlankTapKeyboardDismissal taps=new BlankTapKeyboardDismissal(host);
            assertNull(tap(taps,host.editor));assertNull(tap(taps,host.other));assertNull(tap(taps,host.format));
        }
    }
    @Test public void scrollingLongPressAndCancelledTouchesDoNotDismiss() {
        try(org.robolectric.android.controller.ActivityController<Host> c=Robolectric.buildActivity(Host.class).setup().visible().windowFocusChanged(true)) {
            Host host=c.get();host.editor.requestFocus();Shadows.shadowOf(host).setCurrentFocus(host.editor);BlankTapKeyboardDismissal taps=new BlankTapKeyboardDismissal(host);float[] p=point(host.blank);
            event(taps,MotionEvent.ACTION_DOWN,p,100);event(taps,MotionEvent.ACTION_MOVE,new float[]{p[0],p[1]+100},130);
            assertNull(event(taps,MotionEvent.ACTION_UP,p,150));
            event(taps,MotionEvent.ACTION_DOWN,p,100);assertNull(event(taps,MotionEvent.ACTION_UP,p,100+ViewConfiguration.getLongPressTimeout()+1));
            event(taps,MotionEvent.ACTION_DOWN,p,100);event(taps,MotionEvent.ACTION_CANCEL,p,130);assertNull(event(taps,MotionEvent.ACTION_UP,p,150));
        }
    }
}

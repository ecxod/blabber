package de.xmpp.blabber.ui.util;

import android.app.Activity;
import android.graphics.Rect;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.AbsListView;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.TextView;
import androidx.recyclerview.widget.RecyclerView;

/** Recognizes a short tap on unused space without consuming any touch events. */
public final class BlankTapKeyboardDismissal {
    private final Activity activity;
    private EditText editor;
    private float downX,downY;
    private long downTime;
    public BlankTapKeyboardDismissal(Activity activity) {this.activity=activity;}

    public EditText onTouchEvent(MotionEvent event) {
        int action=event.getActionMasked();
        if(action==MotionEvent.ACTION_DOWN) {
            View focus=activity.getCurrentFocus();
            editor=focus instanceof EditText && blankAt(event.getRawX(),event.getRawY())?(EditText)focus:null;
            downX=event.getRawX();downY=event.getRawY();downTime=event.getEventTime();
        } else if(action==MotionEvent.ACTION_MOVE) {
            int slop=ViewConfiguration.get(activity).getScaledTouchSlop();
            if(Math.abs(event.getRawX()-downX)>slop || Math.abs(event.getRawY()-downY)>slop)editor=null;
        } else if(action==MotionEvent.ACTION_UP) {
            EditText result=editor;editor=null;
            return event.getEventTime()-downTime<ViewConfiguration.getLongPressTimeout()
                    && blankAt(event.getRawX(),event.getRawY())?result:null;
        } else if(action==MotionEvent.ACTION_CANCEL || action==MotionEvent.ACTION_POINTER_DOWN) editor=null;
        return null;
    }
    private boolean blankAt(float x,float y) {
        View root=activity.getWindow().getDecorView();
        int[] origin=new int[2];root.getLocationOnScreen(origin);
        View hit=deepest(root,(int)x-origin[0],(int)y-origin[1]);
        if(hit==null)return false;
        if(hit instanceof EditText || hit instanceof android.widget.ProgressBar)return false;
        if(hit instanceof TextView) {
            TextView text=(TextView)hit;
            if(text.length()>0 || text.isTextSelectable() || text.getMovementMethod()!=null)return false;
            for(android.graphics.drawable.Drawable drawable:text.getCompoundDrawables())if(drawable!=null)return false;
        }
        if(hit instanceof ImageView && ((ImageView)hit).getDrawable()!=null)return false;
        for(View current=hit;current!=null;) {
            // An empty part of a scrolling list is free space, although the list handles gestures.
            if(current.isClickable() && !(current instanceof AbsListView) && !(current instanceof RecyclerView))return false;
            android.view.ViewParent parent=current.getParent();current=parent instanceof View?(View)parent:null;
        }
        return true;
    }
    private View deepest(View view,int x,int y) {
        Rect bounds=new Rect();
        if(view.getVisibility()!=View.VISIBLE || !view.getGlobalVisibleRect(bounds) || !bounds.contains(x,y))return null;
        if(view instanceof ViewGroup) {
            ViewGroup group=(ViewGroup)view;
            View child=null;float z=-Float.MAX_VALUE;
            for(int i=0;i<group.getChildCount();i++) {
                View candidate=group.getChildAt(i);
                if(candidate.getVisibility()==View.VISIBLE && candidate.getZ()>=z
                        && candidate.getGlobalVisibleRect(bounds) && bounds.contains(x,y)) {child=candidate;z=candidate.getZ();}
            }
            if(child!=null)return deepest(child,x,y);
        }
        return view;
    }
}

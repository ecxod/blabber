package eu.siacs.conversations.reactions;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.widget.AppCompatButton;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import eu.siacs.conversations.R;
import eu.siacs.conversations.entities.Message;
import eu.siacs.conversations.ui.XmppActivity;
import eu.siacs.conversations.ui.util.StyledAttributes;
import me.drakeet.support.toast.ToastCompat;

public final class ReactionUi {
    private ReactionUi() { }
    private static int dp(XmppActivity activity,int value) { return Math.round(value*activity.getResources().getDisplayMetrics().density); }

    /** Bind all clickable media children too, so a thumbnail cannot swallow the long press. */
    public static void bind(XmppActivity activity,Message message,View row,Runnable more) {
        if(activity.xmppConnectionService==null) return;
        ReactionManager manager=activity.xmppConnectionService.getReactionManager();
        View.OnLongClickListener listener=v -> show(activity,message,row,more);
        boolean eligible=ReactionManager.eligible(message);
        for(int id:new int[]{R.id.message_box,R.id.message_body,R.id.message_image,R.id.message_image_gif,
                R.id.images,R.id.download_button,R.id.audio_player,R.id.play_pause}) {
            View target=row.findViewById(id);
            if(target!=null) target.setOnLongClickListener(eligible?listener:null);
        }
        TextView badge=row.findViewById(R.id.message_reactions); if(badge==null) return;
        Map<String,Integer> counts=new LinkedHashMap<>();
        boolean ownReaction=false;
        String ownIdentity=manager.ownIdentity((eu.siacs.conversations.entities.Conversation)message.getConversation());
        for(ReactionStore.Entry entry:manager.store().get(message)) {
            if(entry.sender.equals(ownIdentity) && !entry.emojis.isEmpty()) ownReaction=true;
            for(String emoji:entry.emojis)
                counts.put(emoji,counts.containsKey(emoji)?counts.get(emoji)+1:1);
        }
        badge.setVisibility(counts.isEmpty()?View.GONE:View.VISIBLE);
        StringBuilder text=new StringBuilder();
        for(Map.Entry<String,Integer> count:counts.entrySet()) {
            if(text.length()>0) text.append("  "); text.append(count.getKey()).append(' ').append(count.getValue());
        }
        badge.setText(text); badge.setContentDescription(activity.getString(R.string.reactions)+": "+text);
        badge.setSelected(ownReaction);
        GradientDrawable shape=new GradientDrawable(); shape.setCornerRadius(dp(activity,14));
        shape.setColor(StyledAttributes.getColor(activity,R.attr.color_background_secondary));
        shape.setStroke(dp(activity,1),StyledAttributes.getColor(activity,
                badge.isSelected()?R.attr.colorAccent:R.attr.color_background_tertiary));
        badge.setBackground(shape);
        badge.setOnClickListener(v -> show(activity,message,row,more));
    }

    public static boolean show(XmppActivity activity,Message message,View row,Runnable more) {
        if(activity.xmppConnectionService==null) return false;
        ReactionManager manager=activity.xmppConnectionService.getReactionManager();
        if(manager.target(message)==null) return false;
        LinearLayout content=new LinearLayout(activity); content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(activity,8),dp(activity,8),dp(activity,8),dp(activity,8));
        HorizontalScrollView scroll=new HorizontalScrollView(activity);
        LinearLayout strip=new LinearLayout(activity); strip.setId(R.id.message_quick_reactions); scroll.addView(strip);
        content.addView(scroll);
        View bubble=row.findViewById(R.id.message_box);
        if(bubble!=null && bubble.getWidth()>0 && bubble.getHeight()>0) {
            float scale=Math.min(1f,dp(activity,300)/(float)bubble.getWidth());
            Bitmap image=Bitmap.createBitmap(Math.max(1,(int)(bubble.getWidth()*scale)),
                    Math.max(1,Math.min(dp(activity,150),(int)(bubble.getHeight()*scale))),Bitmap.Config.ARGB_8888);
            Canvas canvas=new Canvas(image); canvas.scale(scale,scale); bubble.draw(canvas);
            ImageView preview=new ImageView(activity); preview.setImageBitmap(image); preview.setAdjustViewBounds(true);
            content.addView(preview); preview.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        }
        ScrollView peopleScroll=new ScrollView(activity); TextView people=new TextView(activity);
        people.setPadding(dp(activity,12),dp(activity,12),dp(activity,12),dp(activity,12));
        List<ReactionStore.Entry> reactors=manager.store().get(message); StringBuilder names=new StringBuilder();
        for(ReactionStore.Entry entry:reactors) if(!entry.emojis.isEmpty()) {
            if(names.length()>0) names.append('\n');
            names.append(entry.name).append("  ").append(android.text.TextUtils.join(" ",entry.emojis));
        }
        people.setText(names.length()==0?activity.getString(R.string.reaction_first):names.toString());
        peopleScroll.addView(people); content.addView(peopleScroll,new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,Math.min(dp(activity,160),dp(activity,Math.max(1,reactors.size())*40+24))));
        AlertDialog.Builder builder=new AlertDialog.Builder(activity).setTitle(R.string.reactions).setView(content)
                .setNegativeButton(R.string.cancel,null);
        if(more!=null) builder.setNeutralButton(R.string.reaction_more_actions,(d,w)->row.post(more));
        AlertDialog dialog=builder.create();
        List<String> own=manager.own(message);
        for(String emoji:ReactionPayload.SUGGESTIONS) {
            AppCompatButton button=new AppCompatButton(activity); button.setTag("reaction_"+emoji);
            button.setText(emoji); button.setTextSize(25); button.setSelected(own.contains(emoji));
            button.setMinWidth(0); button.setMinimumWidth(dp(activity,48)); button.setContentDescription(emoji);
            if(own.contains(emoji)) button.setBackgroundColor(StyledAttributes.getColor(activity,R.attr.color_background_tertiary));
            strip.addView(button,new LinearLayout.LayoutParams(dp(activity,48),dp(activity,52)));
            button.setOnClickListener(v->{ if(manager.toggle(message,emoji)) dialog.dismiss(); else failure(activity); });
        }
        AppCompatButton plus=new AppCompatButton(activity); plus.setId(R.id.reaction_choose_emoji);
        plus.setText("+"); plus.setTextSize(26); plus.setMinWidth(0); plus.setMinimumWidth(dp(activity,48));
        plus.setContentDescription(activity.getString(R.string.reaction_choose_emoji));
        strip.addView(plus,new LinearLayout.LayoutParams(dp(activity,48),dp(activity,52)));
        plus.setOnClickListener(v->{dialog.dismiss(); picker(activity,message,manager);});
        if(!own.isEmpty()) {
            AppCompatButton remove=new AppCompatButton(activity); remove.setText(R.string.reaction_remove);
            content.addView(remove); remove.setOnClickListener(v->{
                if(manager.send(message,new ArrayList<>())) dialog.dismiss(); else failure(activity);
            });
        }
        dialog.show(); return true;
    }

    private static void failure(XmppActivity activity) {
        ToastCompat.makeText(activity,R.string.reaction_send_failed,Toast.LENGTH_LONG).show();
    }
    private static void picker(XmppActivity activity,Message message,ReactionManager manager) {
        LinearLayout content=new LinearLayout(activity); content.setOrientation(LinearLayout.VERTICAL);
        EditText search=new EditText(activity); search.setId(R.id.reaction_emoji_search);
        search.setHint(R.string.reaction_search); search.setSingleLine(true); content.addView(search);
        RecyclerView grid=new RecyclerView(activity); grid.setId(R.id.reaction_emoji_grid);
        int columns=Math.max(4,Math.min(8,(int)(activity.getResources().getDisplayMetrics().widthPixels/
                activity.getResources().getDisplayMetrics().density/48)));
        grid.setLayoutManager(new GridLayoutManager(activity,columns));
        content.addView(grid,new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,dp(activity,320)));
        AlertDialog dialog=new AlertDialog.Builder(activity).setTitle(R.string.reaction_choose_emoji)
                .setView(content).setNegativeButton(R.string.cancel,null).create();
        class Emojis extends RecyclerView.Adapter<EmojiHolder> {
            List<EmojiCatalog.Entry> entries=EmojiCatalog.get(activity).entries;
            @Override public int getItemCount(){return entries.size();}
            @Override public EmojiHolder onCreateViewHolder(ViewGroup parent,int type){
                AppCompatButton button=new AppCompatButton(activity); button.setTextSize(26);
                button.setMinWidth(0); button.setMinimumWidth(0);
                button.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,dp(activity,52)));
                return new EmojiHolder(button);
            }
            @Override public void onBindViewHolder(EmojiHolder holder,int position){
                EmojiCatalog.Entry entry=entries.get(position); holder.button.setText(entry.emoji);
                holder.button.setContentDescription(entry.title()); holder.button.setTag("emoji_"+entry.emoji);
                holder.button.setOnClickListener(v->{if(manager.toggle(message,entry.emoji)) dialog.dismiss();else failure(activity);});
            }
        }
        Emojis adapter=new Emojis(); grid.setAdapter(adapter);
        search.addTextChangedListener(new TextWatcher(){
            @Override public void beforeTextChanged(CharSequence value,int start,int count,int after){}
            @Override public void onTextChanged(CharSequence value,int start,int before,int count){
                adapter.entries=EmojiCatalog.get(activity).search(value.toString()); adapter.notifyDataSetChanged();
            }
            @Override public void afterTextChanged(Editable value){}
        });
        dialog.show();
    }
    private static final class EmojiHolder extends RecyclerView.ViewHolder {
        final AppCompatButton button;
        EmojiHolder(AppCompatButton button){super(button);this.button=button;}
    }
}

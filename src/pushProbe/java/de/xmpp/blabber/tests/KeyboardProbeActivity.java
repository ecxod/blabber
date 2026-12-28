package de.xmpp.blabber.tests;

import android.app.Activity;
import android.os.Bundle;
import android.text.InputType;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import de.xmpp.blabber.R;

/** Empty isolated editor; never reads or writes normal chat input. */
public final class KeyboardProbeActivity extends Activity {
    @Override public void onCreate(Bundle state) {
        setTheme(R.style.ConversationsTheme);
        super.onCreate(state);
        String mode = getIntent().getStringExtra("mode");
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(32,32,32,32);
        TextView title = new TextView(this);
        title.setText("Blabber Tastatur-Test: " + mode);
        title.setTextSize(24);
        layout.addView(title);
        EditText editor = new EditText(this);
        editor.setTag("keyboard_probe_input");
        editor.setHint("Leeres Testfeld");
        int input = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES | InputType.TYPE_TEXT_FLAG_AUTO_CORRECT;
        if ("noSuggestions".equals(mode)) input |= InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS;
        editor.setInputType(input);
        editor.setImeOptions(EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_ACTION_SEND);
        if ("privateToolbar".equals(mode)) editor.setPrivateImeOptions("disableToolbar=true");
        layout.addView(editor,new LinearLayout.LayoutParams(-1,-2));
        setContentView(layout);
        getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        editor.requestFocus();
        editor.postDelayed(() -> ((InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).showSoftInput(editor,InputMethodManager.SHOW_IMPLICIT),300);
    }
}

package de.xmpp.blabber.ui;

import android.os.Bundle;
import android.widget.TextView;
import de.xmpp.blabber.R;
import de.xmpp.blabber.utils.ThemeHelper;

public class AboutActivity extends XmppActivity {
    @Override protected void refreshUiReal() { }
    @Override void onBackendConnected() { }

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setTheme(ThemeHelper.find(this));
        setContentView(R.layout.activity_about);
        setSupportActionBar(findViewById(R.id.toolbar));
        configureActionBar(getSupportActionBar());
        setPlainText(R.id.aboutmessage, R.string.pref_about_message);
        setPlainText(R.id.libraries, R.string.pref_about_libraries);
    }

    private void setPlainText(int viewId, int textId) {
        TextView text = findViewById(viewId);
        text.setAutoLinkMask(0);
        text.setLinksClickable(false);
        text.setMovementMethod(null);
        text.setText(getText(textId));
    }
}

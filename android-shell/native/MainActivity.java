package ca.stirlingelectrical.app;

import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.view.WindowManager;
import android.webkit.WebView;
import androidx.activity.OnBackPressedCallback;
import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {
    static final String HOME = "https://stirlingelectrical.github.io/stirling-app/";

    private boolean isWallCam(Intent i) {
        return i != null && i.getComponent() != null && i.getComponent().getClassName().endsWith("WallCam");
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        registerPlugin(StirlingPhone.class);
        super.onCreate(savedInstanceState);
        // Back gesture: step back inside the app (closes cameras and pop-ups) instead of leaving it
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                WebView w = getBridge() != null ? getBridge().getWebView() : null;
                if (w != null && w.canGoBack()) w.goBack();
                else moveTaskToBack(true);
            }
        });
        handle(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        handle(intent);
    }

    private void handle(Intent i) {
        boolean wc = isWallCam(i);
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(wc);
            setTurnScreenOn(wc);
        } else if (wc) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
        }
        if (wc && getBridge() != null && getBridge().getWebView() != null) {
            getBridge().getWebView().post(() -> getBridge().getWebView().loadUrl(HOME + "?go=wallcam"));
        }
    }
}

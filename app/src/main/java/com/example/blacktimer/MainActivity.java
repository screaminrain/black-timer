package com.example.blacktimer;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.os.Vibrator;
import android.text.InputType;
import android.util.Log;
import android.util.TypedValue;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.TextView;

/**
 * 极简黑屏计时器（v10）
 * 普通：显示数字，轻触开始/停止，长按归零
 * 盲猜（左下）：开始后隐藏数字，凭感觉按停，停下即退出盲猜并显示实际用时
 * 目标（底部正中）：设定目标时长，开始后隐藏数字，按停后显示 实际用时 + 偏差
 * 横屏（右下）：切换横竖屏
 */
public class MainActivity extends Activity {

    private static final String TAG = "BlackTimer";

    private static final int MODE_NORMAL = 0;
    private static final int MODE_BLIND = 1;
    private static final int MODE_TARGET = 2;

    private TextView timerText;
    private TextView infoText;
    private TextView rotateBtn;
    private TextView blindBtn;
    private TextView targetBtn;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private boolean running = false;
    private long startElapsed = 0L;
    private long accumulated = 0L;

    private long longPressTimeout;
    private boolean longPressFired = false;
    private boolean touchOnButton = false;

    private int mode = MODE_NORMAL;
    private long targetMs = 10000L;

    private final Runnable ticker = new Runnable() {
        @Override public void run() {
            if (running) {
                timerText.setText(format(SystemClock.elapsedRealtime() - startElapsed));
                handler.postDelayed(this, 16);
            }
        }
    };

    private final Runnable longPressRunnable = new Runnable() {
        @Override public void run() {
            longPressFired = true;
            resetTimer();
            Log.d(TAG, "LONG PRESS -> reset");
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Log.d(TAG, "onCreate start");
        longPressTimeout = ViewConfiguration.getLongPressTimeout();
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        setContentView(R.layout.activity_main);
        timerText = findViewById(R.id.timer_text);
        infoText = findViewById(R.id.info_text);
        timerText.setTextColor(Color.WHITE);
        timerText.setText(format(0L));
        fitTextToScreen();

        timerText.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override
            public void onLayoutChange(View v, int left, int top, int right, int bottom,
                                       int oldLeft, int oldTop, int oldRight, int oldBottom) {
                applyFit();
            }
        });

        infoText.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override
            public void onLayoutChange(View v, int left, int top, int right, int bottom,
                                       int oldLeft, int oldTop, int oldRight, int oldBottom) {
                applyFit();
            }
        });

        rotateBtn = findViewById(R.id.rotate_btn);
        rotateBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { toggleOrientation(); }
        });
        updateRotateButtonText();

        blindBtn = findViewById(R.id.blind_btn);
        blindBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { toggleBlindMode(); }
        });

        targetBtn = findViewById(R.id.target_btn);
        targetBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showTargetDialog(); }
        });

        updateAllButtonTexts();
        enterImmersive();
        Log.d(TAG, "onCreate end");
    }

    private void fitTextToScreen() {
        timerText.post(new Runnable() {
            @Override public void run() { applyFit(); }
        });
    }

    private void applyFit() {
        try {
            int viewW = timerText.getWidth();
            int viewH = timerText.getHeight();
            if (viewW <= 0 || viewH <= 0) return;
            int w = viewW - timerText.getPaddingLeft() - timerText.getPaddingRight();
            int h = viewH - timerText.getPaddingTop() - timerText.getPaddingBottom();
            if (w <= 0 || h <= 0) return;
            float density = getResources().getDisplayMetrics().density;
            // 信息行悬浮在顶部、不参与布局；这里只按它的高度收紧字号上限，保证数字不被压住，
            // 数字的垂直位置始终不变。
            int topReserve = 0;
            if (infoText != null && infoText.getVisibility() == View.VISIBLE) {
                int infoBottom = infoText.getBottom();
                if (infoBottom <= 0) infoBottom = (int) (60 * density);
                topReserve = infoBottom + (int) (8 * density);
            }
            int centerY = timerText.getPaddingTop() + h / 2;
            int maxHalf = Math.min(centerY - topReserve,
                    timerText.getPaddingTop() + h - centerY);
            if (maxHalf < 0) maxHalf = 0;
            String sample = "00:00.00";
            android.graphics.Paint paint = timerText.getPaint();
            paint.setTextSize(1000f);
            float measuredWidth = paint.measureText(sample);
            if (measuredWidth <= 0) return;
            android.graphics.Paint.FontMetrics fm = paint.getFontMetrics();
            float lineHeight = fm.descent - fm.ascent;
            float byWidth = (w - 48f) / measuredWidth * 1000f;
            float byHeight = lineHeight > 0f ? (2f * maxHalf * 0.92f) / lineHeight * 1000f : byWidth;
            float targetPx = Math.min(byWidth, byHeight);
            float sp = targetPx / getResources().getDisplayMetrics().scaledDensity;
            if (sp < 20f) sp = 20f;
            if (sp > 400f) sp = 400f;
            float curSp = timerText.getTextSize() / getResources().getDisplayMetrics().scaledDensity;
            if (Math.abs(sp - curSp) < 0.5f) return;
            timerText.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        } catch (Throwable t) {
            Log.e(TAG, "applyFit fail", t);
        }
    }

    private boolean hitButton(TextView btn, MotionEvent ev) {
        if (btn == null || btn.getWidth() == 0) return false;
        int[] loc = new int[2];
        btn.getLocationInWindow(loc);
        float x = ev.getX();
        float y = ev.getY();
        int pad = (int) (12 * getResources().getDisplayMetrics().density);
        return x >= loc[0] - pad && x <= loc[0] + btn.getWidth() + pad
                && y >= loc[1] - pad && y <= loc[1] + btn.getHeight() + pad;
    }

    private boolean isInsideAnyButton(MotionEvent ev) {
        return hitButton(rotateBtn, ev) || hitButton(blindBtn, ev) || hitButton(targetBtn, ev);
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        final int action = ev.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            if (isInsideAnyButton(ev)) {
                touchOnButton = true;
                return super.dispatchTouchEvent(ev);
            }
            touchOnButton = false;
        }
        if (touchOnButton) {
            boolean handled = super.dispatchTouchEvent(ev);
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                touchOnButton = false;
            }
            return handled;
        }
        switch (action) {
            case MotionEvent.ACTION_DOWN:
                longPressFired = false;
                toggleTimer();
                handler.postDelayed(longPressRunnable, longPressTimeout);
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                handler.removeCallbacks(longPressRunnable);
                longPressFired = false;
                return true;
            default:
                return true;
        }
    }

    // ---------- 盲猜 ----------
    private void toggleBlindMode() {
        if (mode == MODE_BLIND) {
            mode = MODE_NORMAL;
            timerText.setVisibility(View.VISIBLE);
            timerText.setText(format(running ? SystemClock.elapsedRealtime() - startElapsed : accumulated));
            hideInfo();
        } else {
            mode = MODE_BLIND;
            timerText.setVisibility(View.INVISIBLE);
            hideInfo();
        }
        updateAllButtonTexts();
        vibrate(15);
        Log.d(TAG, "mode=" + mode);
    }

    // ---------- 目标时长 ----------
    private void showTargetDialog() {
        final EditText et = new EditText(this);
        et.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        et.setText(String.format("%.0f", targetMs / 1000.0));
        et.setSelectAllOnFocus(true);
        et.setHint("例如 10");
        new AlertDialog.Builder(this)
                .setTitle("设置挑战时长（秒）")
                .setView(et)
                .setPositiveButton("确定", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        try {
                            double s = Double.parseDouble(et.getText().toString().trim());
                            if (s > 0) targetMs = (long) Math.round(s * 1000);
                        } catch (Throwable ignore) { }
                        enterTargetMode();
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void enterTargetMode() {
        mode = MODE_TARGET;
        running = false;
        handler.removeCallbacks(ticker);
        accumulated = 0L;
        timerText.setText(format(0L));
        timerText.setVisibility(View.INVISIBLE);
        infoText.setText(String.format("挑战 %.2f 秒 · 点屏幕开始", targetMs / 1000.0));
        infoText.setVisibility(View.VISIBLE);
        fitTextToScreen();
        updateAllButtonTexts();
        vibrate(15);
        Log.d(TAG, "enter TARGET " + targetMs + "ms");
    }

    private void updateAllButtonTexts() {
        if (blindBtn != null) blindBtn.setText(mode == MODE_BLIND ? "显示" : "盲猜");
        if (targetBtn != null) {
            if (mode == MODE_TARGET) {
                double s = targetMs / 1000.0;
                targetBtn.setText(s == Math.floor(s) ? String.format("%.0fs", s) : String.format("%.1fs", s));
            } else {
                targetBtn.setText("挑战");
            }
        }
    }

    private void hideInfo() {
        if (infoText != null) infoText.setVisibility(View.GONE);
        fitTextToScreen();
    }

    // ---------- 方向 ----------
    private void toggleOrientation() {
        int o = getResources().getConfiguration().orientation;
        if (o == Configuration.ORIENTATION_LANDSCAPE) {
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        } else {
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE);
        }
    }

    private void updateRotateButtonText() {
        if (rotateBtn == null) return;
        int o = getResources().getConfiguration().orientation;
        rotateBtn.setText(o == Configuration.ORIENTATION_LANDSCAPE ? "竖屏" : "横屏");
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        fitTextToScreen();
        enterImmersive();
        updateRotateButtonText();
    }

    // ---------- 计时 ----------
    private void toggleTimer() {
        long now = SystemClock.elapsedRealtime();
        if (running) {
            accumulated = now - startElapsed;
            running = false;
            handler.removeCallbacks(ticker);
            timerText.setText(format(accumulated));
            timerText.setVisibility(View.VISIBLE);
            if (mode == MODE_TARGET) {
                long dev = accumulated - targetMs;
                infoText.setText(String.format("挑战 %.2fs    实际 %.2fs    偏差 %+.2fs",
                        targetMs / 1000.0, accumulated / 1000.0, dev / 1000.0));
                infoText.setVisibility(View.VISIBLE);
                fitTextToScreen();
                mode = MODE_NORMAL;
                updateAllButtonTexts();
                vibrate(40);
            } else if (mode == MODE_BLIND) {
                mode = MODE_NORMAL;
                updateAllButtonTexts();
                hideInfo();
                vibrate(40);
            }
            Log.d(TAG, "STOP at " + accumulated + "ms modeWas=" + mode);
        } else {
            startElapsed = now - accumulated;
            running = true;
            if (mode == MODE_BLIND) {
                timerText.setVisibility(View.INVISIBLE);
                hideInfo();
                vibrate(40);
            } else if (mode == MODE_TARGET) {
                timerText.setVisibility(View.INVISIBLE);
                infoText.setText(String.format("挑战 %.2fs · 计时中…", targetMs / 1000.0));
                infoText.setVisibility(View.VISIBLE);
                fitTextToScreen();
                vibrate(40);
            } else {
                timerText.setVisibility(View.VISIBLE);
                hideInfo();
            }
            handler.post(ticker);
            Log.d(TAG, "START by=" + accumulated + " mode=" + mode);
        }
    }

    private void resetTimer() {
        running = false;
        handler.removeCallbacks(ticker);
        accumulated = 0L;
        timerText.setText(format(0L));
        if (mode == MODE_BLIND) {
            timerText.setVisibility(View.INVISIBLE);
            hideInfo();
        } else if (mode == MODE_TARGET) {
            timerText.setVisibility(View.INVISIBLE);
            infoText.setText(String.format("挑战 %.2f 秒 · 点屏幕开始", targetMs / 1000.0));
            infoText.setVisibility(View.VISIBLE);
            fitTextToScreen();
        } else {
            timerText.setVisibility(View.VISIBLE);
            hideInfo();
        }
        if (mode != MODE_NORMAL) vibrate(20);
        Log.d(TAG, "RESET");
    }

    private void vibrate(long ms) {
        try {
            Vibrator v = (Vibrator) getSystemService(android.content.Context.VIBRATOR_SERVICE);
            if (v != null && v.hasVibrator()) v.vibrate(ms);
        } catch (Throwable t) {
            Log.e(TAG, "vibrate fail", t);
        }
    }

    private String format(long ms) {
        if (ms < 0) ms = 0;
        long hundredths = (ms / 10) % 100;
        long totalSeconds = ms / 1000;
        long seconds = totalSeconds % 60;
        long minutes = totalSeconds / 60;
        return String.format("%02d:%02d.%02d", minutes, seconds, hundredths);
    }

    private void enterImmersive() {
        try {
            getWindow().setStatusBarColor(Color.BLACK);
            getWindow().setNavigationBarColor(Color.BLACK);
            if (Build.VERSION.SDK_INT >= 30) {
                getWindow().setDecorFitsSystemWindows(false);
                android.view.WindowInsetsController c = getWindow().getInsetsController();
                if (c != null) {
                    c.hide(android.view.WindowInsets.Type.systemBars());
                    c.setSystemBarsBehavior(
                            android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                }
            } else {
                getWindow().getDecorView().setSystemUiVisibility(
                        View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                                | View.SYSTEM_UI_FLAG_FULLSCREEN
                                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
            }
        } catch (Throwable t) {
            Log.e(TAG, "immersive fail", t);
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) enterImmersive();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        handler.removeCallbacks(ticker);
        handler.removeCallbacks(longPressRunnable);
    }
}

package com.fa.baiboly.ui.common;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.os.Build;
import android.view.Choreographer;
import android.view.View;

import androidx.annotation.NonNull;

import java.util.Random;

/**
 * Neige qui tombe, dessinée directement au Canvas par-dessus l'écran.
 *
 * <p>Le rendu reste volontairement très léger : au plus {@link #MAX_FLAKES}
 * flocons (deux cercles chacun) et quelques tselatra (étincelles dorées).
 * Aucune allocation dans {@link #onDraw}, aucun bitmap, aucune image : juste
 * des cercles et des traits.</p>
 *
 * <p>L'animation s'arrête d'elle-même dès que la vue n'est plus visible
 * (fenêtre en arrière-plan, écran quitté) et respecte le réglage système
 * « supprimer les animations » : dans ce cas, la neige reste fixe.</p>
 */
public class SnowfallView extends View {

    /** Plafond dur : même sur une grande tablette, le nombre de flocons est borné. */
    private static final int MAX_FLAKES = 80;
    /** Étincelles dorées, discrètes, dans la partie haute de l'écran. */
    private static final int SPARKLES = 7;

    private static final int SNOW_NIGHT = Color.WHITE;
    private static final int SNOW_DAY = Color.rgb(116, 146, 178);
    private static final int SPARKLE_NIGHT = Color.rgb(255, 216, 138);
    private static final int SPARKLE_DAY = Color.rgb(198, 146, 40);

    private final Paint flakePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sparklePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Random random = new Random();
    private final float density;

    private final float[] flakeX = new float[MAX_FLAKES];
    private final float[] flakeY = new float[MAX_FLAKES];
    private final float[] flakeRadius = new float[MAX_FLAKES];
    private final float[] flakeSpeed = new float[MAX_FLAKES];
    private final float[] flakeSway = new float[MAX_FLAKES];
    private final float[] flakePhase = new float[MAX_FLAKES];
    private final float[] flakeAlpha = new float[MAX_FLAKES];
    private int flakeCount;

    private final float[] sparkleX = new float[SPARKLES];
    private final float[] sparkleY = new float[SPARKLES];
    private final float[] sparkleRadius = new float[SPARKLES];
    private final float[] sparklePhase = new float[SPARKLES];

    /**
     * La neige se redessine à 60 images/s au plus, même si l'écran est en
     * 120 Hz : le mouvement reste fluide, le coût reste constant.
     */
    private static final long FRAME_INTERVAL_NANOS = 16_666_667L;

    private float widthPx;
    private float heightPx;
    private float time;
    private boolean running;
    private long lastFrameNanos;
    private long lastDrawNanos;

    private final Choreographer.FrameCallback frameCallback = frameTimeNanos -> {
        if (!running) return;

        long sinceDraw = frameTimeNanos - lastDrawNanos;
        if (lastDrawNanos != 0 && sinceDraw < FRAME_INTERVAL_NANOS) {
            Choreographer.getInstance().postFrameCallback(SnowfallView.this.frameCallback);
            return;
        }

        float dt = lastFrameNanos == 0
                ? 0.016f
                : Math.min(0.05f, (frameTimeNanos - lastFrameNanos) / 1_000_000_000f);
        lastFrameNanos = frameTimeNanos;
        lastDrawNanos = frameTimeNanos;
        time += dt;
        step(dt);
        invalidate();
        Choreographer.getInstance().postFrameCallback(SnowfallView.this.frameCallback);
    };

    public SnowfallView(Context context) {
        super(context);
        density = context.getResources().getDisplayMetrics().density;

        flakePaint.setStyle(Paint.Style.FILL);
        glowPaint.setStyle(Paint.Style.FILL);
        sparklePaint.setStyle(Paint.Style.STROKE);
        sparklePaint.setStrokeCap(Paint.Cap.ROUND);
        sparklePaint.setStrokeWidth(Math.max(1f, 0.9f * density));

        setWillNotDraw(false);
        setClickable(false);
        setFocusable(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        widthPx = w;
        heightPx = h;
        rebuild();
    }

    /** (Re)crée les flocons pour la taille courante. */
    private void rebuild() {
        if (widthPx <= 0 || heightPx <= 0) return;

        // ~0,15 flocon par dp de largeur : dense mais jamais lourd.
        flakeCount = Math.max(24, Math.min(MAX_FLAKES,
                Math.round(widthPx / density * 0.15f)));

        for (int i = 0; i < flakeCount; i++) {
            spawnFlake(i, true);
        }
        for (int i = 0; i < SPARKLES; i++) {
            sparkleX[i] = random.nextFloat() * widthPx;
            sparkleY[i] = random.nextFloat() * heightPx * 0.6f;
            sparkleRadius[i] = (1.4f + random.nextFloat() * 2.2f) * density;
            sparklePhase[i] = random.nextFloat() * 6.283f;
        }
        start();
    }

    /**
     * Donne une nouvelle vie à un flocon. Plus il est proche (grand), plus il
     * tombe vite : c'est ce qui donne la profondeur.
     */
    private void spawnFlake(int i, boolean anywhere) {
        float depth = random.nextFloat();
        flakeRadius[i] = (1.3f + depth * 3.4f) * density;
        flakeSpeed[i] = (16f + depth * 42f) * density;
        flakeSway[i] = (5f + random.nextFloat() * 13f) * density;
        flakePhase[i] = random.nextFloat() * 6.283f;
        flakeAlpha[i] = 70f + depth * 150f;
        flakeX[i] = random.nextFloat() * widthPx;
        flakeY[i] = anywhere ? random.nextFloat() * heightPx : -flakeRadius[i] * 3f;
    }

    private void step(float dt) {
        // Léger vent qui change de sens lentement : la neige dérive au lieu
        // de tomber bien droit.
        float wind = 10f * density
                * (0.6f + 0.4f * (float) Math.sin(time * 0.35f));

        for (int i = 0; i < flakeCount; i++) {
            flakeY[i] += flakeSpeed[i] * dt;
            flakeX[i] += (wind + flakeSway[i]
                    * (float) Math.sin(time * 0.8f + flakePhase[i])) * dt;

            if (flakeY[i] - flakeRadius[i] > heightPx) {
                spawnFlake(i, false);
            }

            float margin = flakeRadius[i] + 2f * density;
            if (flakeX[i] < -margin) {
                flakeX[i] = widthPx + margin;
            } else if (flakeX[i] > widthPx + margin) {
                flakeX[i] = -margin;
            }
        }
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        if (flakeCount == 0) return;

        boolean night = isNight();
        int snow = night ? SNOW_NIGHT : SNOW_DAY;

        for (int i = 0; i < flakeCount; i++) {
            float r = flakeRadius[i];

            // Halo très léger : donne un aspect « flocon lumineux ».
            glowPaint.setColor(snow);
            glowPaint.setAlpha((int) (flakeAlpha[i] * 0.14f));
            canvas.drawCircle(flakeX[i], flakeY[i], r * 2.2f, glowPaint);

            flakePaint.setColor(snow);
            flakePaint.setAlpha((int) flakeAlpha[i]);
            canvas.drawCircle(flakeX[i], flakeY[i], r, flakePaint);
        }

        // Tselatra : petites étoiles dorées qui scintillent.
        sparklePaint.setColor(night ? SPARKLE_NIGHT : SPARKLE_DAY);
        for (int i = 0; i < SPARKLES; i++) {
            float twinkle = (float) (0.5 + 0.5
                    * Math.sin(time * 1.7f + sparklePhase[i]));
            sparklePaint.setAlpha((int) (30f + 195f * twinkle * twinkle));

            float cx = sparkleX[i];
            float cy = sparkleY[i];
            float r = sparkleRadius[i] * (0.75f + 0.5f * twinkle);
            float d = r * 0.42f;

            canvas.drawLine(cx - r, cy, cx + r, cy, sparklePaint);
            canvas.drawLine(cx, cy - r, cx, cy + r, sparklePaint);
            canvas.drawLine(cx - d, cy - d, cx + d, cy + d, sparklePaint);
            canvas.drawLine(cx - d, cy + d, cx + d, cy - d, sparklePaint);
        }
    }

    private boolean isNight() {
        int mode = getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK;
        return mode == Configuration.UI_MODE_NIGHT_YES;
    }

    /** Aucune frame n'est demandée si l'écran est caché ou si l'utilisateur
     *  a coupé les animations : aucun coût en arrière-plan. */
    private void start() {
        if (running || flakeCount == 0) return;
        if (!isShown() || getWindowVisibility() != VISIBLE) return;
        if (!animationsEnabled()) {
            invalidate();
            return;
        }
        running = true;
        lastFrameNanos = 0;
        lastDrawNanos = 0;
        Choreographer.getInstance().postFrameCallback(frameCallback);
    }

    private void stop() {
        if (!running) return;
        running = false;
        Choreographer.getInstance().removeFrameCallback(frameCallback);
    }

    private static boolean animationsEnabled() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            return ValueAnimator.areAnimatorsEnabled();
        }
        return true;
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        start();
    }

    @Override
    protected void onDetachedFromWindow() {
        stop();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onVisibilityChanged(@NonNull View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        if (visibility == VISIBLE) {
            start();
        } else {
            stop();
        }
    }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (visibility == VISIBLE) {
            start();
        } else {
            stop();
        }
    }
}

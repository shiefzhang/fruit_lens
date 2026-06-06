package com.example.seldurian;

import android.content.Context;
import android.graphics.Matrix;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.widget.ImageView;

public class ZoomImageView extends ImageView {
    private final Matrix baseMatrix = new Matrix();
    private final Matrix drawMatrix = new Matrix();
    private GestureDetector gestureDetector;
    private ScaleGestureDetector scaleDetector;
    private float minScale = 1f;
    private float currentScale = 1f;
    private float lastX;
    private float lastY;
    private boolean dragging;

    public ZoomImageView(Context context) {
        super(context);
        init(context);
    }

    public ZoomImageView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init(context);
    }

    private void init(Context context) {
        setScaleType(ScaleType.MATRIX);
        setClickable(true);
        gestureDetector = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDoubleTap(MotionEvent event) {
                float target = currentScale > minScale * 1.1f ? minScale : minScale * 2.5f;
                zoomTo(target, event.getX(), event.getY());
                return true;
            }
        });
        scaleDetector = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScale(ScaleGestureDetector detector) {
                zoomTo(currentScale * detector.getScaleFactor(), detector.getFocusX(), detector.getFocusY());
                return true;
            }
        });
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        resetToFit();
    }

    @Override
    public void setImageDrawable(Drawable drawable) {
        super.setImageDrawable(drawable);
        resetToFit();
    }

    private void resetToFit() {
        Drawable drawable = getDrawable();
        if (drawable == null || getWidth() <= 0 || getHeight() <= 0) {
            return;
        }
        float drawableW = drawable.getIntrinsicWidth();
        float drawableH = drawable.getIntrinsicHeight();
        if (drawableW <= 0 || drawableH <= 0) {
            return;
        }
        baseMatrix.reset();

        float fit = Math.min(getWidth() / drawableW, getHeight() / drawableH);
        minScale = fit;
        currentScale = fit;
        float dx = (getWidth() - drawableW * fit) * 0.5f;
        float dy = (getHeight() - drawableH * fit) * 0.5f;
        baseMatrix.postScale(fit, fit);
        baseMatrix.postTranslate(dx, dy);
        drawMatrix.set(baseMatrix);
        setImageMatrix(drawMatrix);
    }

    private void zoomTo(float targetScale, float focusX, float focusY) {
        float next = Math.max(minScale, Math.min(minScale * 6f, targetScale));
        float factor = next / currentScale;
        currentScale = next;
        drawMatrix.postScale(factor, factor, focusX, focusY);
        keepImageInBounds();
        setImageMatrix(drawMatrix);
    }

    private void translate(float dx, float dy) {
        drawMatrix.postTranslate(dx, dy);
        keepImageInBounds();
        setImageMatrix(drawMatrix);
    }

    private void keepImageInBounds() {
        Drawable drawable = getDrawable();
        if (drawable == null) {
            return;
        }
        RectF rect = new RectF(0, 0, drawable.getIntrinsicWidth(), drawable.getIntrinsicHeight());
        drawMatrix.mapRect(rect);
        float dx = 0f;
        float dy = 0f;
        if (rect.width() <= getWidth()) {
            dx = (getWidth() - rect.width()) * 0.5f - rect.left;
        } else if (rect.left > 0) {
            dx = -rect.left;
        } else if (rect.right < getWidth()) {
            dx = getWidth() - rect.right;
        }
        if (rect.height() <= getHeight()) {
            dy = (getHeight() - rect.height()) * 0.5f - rect.top;
        } else if (rect.top > 0) {
            dy = -rect.top;
        } else if (rect.bottom < getHeight()) {
            dy = getHeight() - rect.bottom;
        }
        drawMatrix.postTranslate(dx, dy);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (getParent() != null) {
            getParent().requestDisallowInterceptTouchEvent(true);
        }
        gestureDetector.onTouchEvent(event);
        scaleDetector.onTouchEvent(event);
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                lastX = event.getX();
                lastY = event.getY();
                dragging = true;
                return true;
            case MotionEvent.ACTION_POINTER_DOWN:
                dragging = false;
                return true;
            case MotionEvent.ACTION_MOVE:
                if (!scaleDetector.isInProgress() && dragging && currentScale > minScale * 1.02f) {
                    float dx = event.getX() - lastX;
                    float dy = event.getY() - lastY;
                    translate(dx, dy);
                    lastX = event.getX();
                    lastY = event.getY();
                }
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                dragging = false;
                performClick();
                return true;
            default:
                return true;
        }
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }
}

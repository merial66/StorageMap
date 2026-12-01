package com.example.storagemap;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.text.TextPaint;
import android.text.TextUtils;
import android.text.format.Formatter;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

public class TreemapView extends View {

    interface Listener {
        void onTap(Node n);
        void onLongPress(Node n);
    }

    private static class Item {
        RectF r;
        Node n;
        int color;
        boolean darkText;
    }

    private static final int MAX_BLOCKS = 40;

    private final List<Item> items = new ArrayList<>();
    private Node node;
    private Listener listener;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint namePaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint subPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final float dp;
    private final GestureDetector detector;

    public TreemapView(Context c) {
        super(c);
        dp = c.getResources().getDisplayMetrics().density;
        namePaint.setTextSize(14 * dp);
        namePaint.setFakeBoldText(true);
        subPaint.setTextSize(12 * dp);
        detector = new GestureDetector(c, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent e) { return true; }
            @Override public boolean onSingleTapUp(MotionEvent e) {
                Node n = find(e.getX(), e.getY());
                if (n != null && listener != null) listener.onTap(n);
                return true;
            }
            @Override public void onLongPress(MotionEvent e) {
                Node n = find(e.getX(), e.getY());
                if (n != null && listener != null) listener.onLongPress(n);
            }
        });
    }

    void setListener(Listener l) { listener = l; }

    void setNode(Node n) {
        node = n;
        relayout();
        invalidate();
    }

    private Node find(float x, float y) {
        for (Item it : items) {
            if (it.r.contains(x, y) && !it.n.other) return it.n;
        }
        return null;
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        relayout();
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        return detector.onTouchEvent(e);
    }

    private void relayout() {
        items.clear();
        if (node == null || getWidth() == 0 || getHeight() == 0) return;

        List<Node> kids = new ArrayList<>();
        for (Node c : node.children) if (c.size > 0) kids.add(c);
        Collections.sort(kids, new Comparator<Node>() {
            @Override public int compare(Node a, Node b) { return Long.compare(b.size, a.size); }
        });

        if (kids.size() > MAX_BLOCKS) {
            long rest = 0;
            int count = kids.size() - (MAX_BLOCKS - 1);
            for (int i = MAX_BLOCKS - 1; i < kids.size(); i++) rest += kids.get(i).size;
            List<Node> top = new ArrayList<>(kids.subList(0, MAX_BLOCKS - 1));
            Node other = new Node("Прочее (" + count + " шт.)", null, false, node, true);
            other.size = rest;
            top.add(other);
            kids = top;
        }
        if (kids.isEmpty()) return;

        float total = 0;
        for (Node k : kids) total += k.size;
        float W = getWidth(), H = getHeight();
        float[] areas = new float[kids.size()];
        for (int i = 0; i < areas.length; i++) {
            areas[i] = Math.max(0.0001f, kids.get(i).size / total * W * H);
        }
        squarify(kids, areas, 0, 0, W, H);
    }

    private void squarify(List<Node> kids, float[] areas, float x, float y, float w, float h) {
        int n = kids.size();
        int i = 0;
        while (i < n) {
            float side = Math.min(w, h);
            if (side <= 0.5f) break;
            float sum = 0, best = Float.MAX_VALUE;
            int j = i;
            while (j < n) {
                float s = sum + areas[j];
                float worst = Math.max(side * side * areas[i] / (s * s),
                        (s * s) / (side * side * areas[j]));
                if (j > i && worst > best) break;
                best = worst;
                sum = s;
                j++;
            }
            float thick = sum / side;
            float off = 0;
            for (int k = i; k < j; k++) {
                float len = areas[k] / thick;
                RectF r;
                if (w >= h) r = new RectF(x, y + off, x + thick, y + off + len);
                else r = new RectF(x + off, y, x + off + len, y + thick);
                off += len;
                items.add(makeItem(kids.get(k), r, k));
            }
            if (w >= h) { x += thick; w -= thick; }
            else { y += thick; h -= thick; }
            i = j;
        }
    }

    private Item makeItem(Node n, RectF r, int index) {
        Item it = new Item();
        it.n = n;
        it.r = r;
        float hue = (index * 47) % 360;
        if (n.other) {
            it.color = Color.rgb(150, 150, 150);
            it.darkText = false;
        } else if (n.isDir) {
            it.color = Color.HSVToColor(new float[]{hue, 0.65f, 0.62f});
            it.darkText = false;
        } else {
            it.color = Color.HSVToColor(new float[]{hue, 0.28f, 0.96f});
            it.darkText = true;
        }
        return it;
    }

    @Override protected void onDraw(Canvas canvas) {
        canvas.drawColor(Color.WHITE);
        if (node == null) return;
        if (items.isEmpty()) {
            subPaint.setColor(Color.GRAY);
            canvas.drawText("Здесь пусто", 16 * dp, 32 * dp, subPaint);
            return;
        }
        float pad = 6 * dp;
        float total = Math.max(1, node.size);
        for (Item it : items) {
            RectF r = it.r;
            fill.setColor(it.color);
            canvas.drawRect(r.left + dp, r.top + dp, r.right - dp, r.bottom - dp, fill);

            float w = r.width() - 2 * pad;
            if (w < 40 * dp || r.height() < 28 * dp) continue;
            int tc = it.darkText ? Color.rgb(30, 30, 30) : Color.WHITE;
            namePaint.setColor(tc);
            subPaint.setColor(tc);

            canvas.save();
            canvas.clipRect(r.left + dp, r.top + dp, r.right - dp, r.bottom - dp);
            String name = TextUtils.ellipsize(it.n.name, namePaint, w, TextUtils.TruncateAt.END).toString();
            canvas.drawText(name, r.left + pad, r.top + pad + 14 * dp, namePaint);
            if (r.height() > 50 * dp) {
                String sub = Formatter.formatFileSize(getContext(), it.n.size)
                        + " · " + Math.round(it.n.size * 100f / total) + "%";
                sub = TextUtils.ellipsize(sub, subPaint, w, TextUtils.TruncateAt.END).toString();
                canvas.drawText(sub, r.left + pad, r.top + pad + 32 * dp, subPaint);
            }
            canvas.restore();
        }
    }
}

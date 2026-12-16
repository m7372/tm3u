package com.alameeere.m3u;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

public class TextAdapter extends BaseAdapter {
    private final LayoutInflater inf;
    private List<String> items = new ArrayList<>();
    public int current = -1;

    public TextAdapter(Context c) { inf = LayoutInflater.from(c); }

    public void set(List<String> l) { items = l; notifyDataSetChanged(); }

    @Override public int getCount() { return items.size(); }
    @Override public Object getItem(int p) { return items.get(p); }
    @Override public long getItemId(int p) { return p; }

    @Override
    public View getView(int pos, View cv, ViewGroup parent) {
        TextView t = (TextView) (cv != null ? cv : inf.inflate(R.layout.item_text, parent, false));
        t.setText(items.get(pos));
        t.setTextColor(pos == current ? 0xFFFFC21A : 0xFFFFFFFF);
        return t;
    }
}

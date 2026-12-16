package com.alameeere.m3u;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

public class ChannelAdapter extends BaseAdapter {
    private final LayoutInflater inf;
    private List<Channel> items = new ArrayList<>();
    public String current;

    public ChannelAdapter(Context c) { inf = LayoutInflater.from(c); }

    public void set(List<Channel> l) { items = l; notifyDataSetChanged(); }
    public List<Channel> list() { return items; }

    @Override public int getCount() { return items.size(); }
    @Override public Object getItem(int p) { return items.get(p); }
    @Override public long getItemId(int p) { return p; }

    static class H { TextView num, name; ImageView logo; }

    @Override
    public View getView(int pos, View cv, ViewGroup parent) {
        H h;
        if (cv == null) {
            cv = inf.inflate(R.layout.item_channel, parent, false);
            h = new H();
            h.num = (TextView) cv.findViewById(R.id.num);
            h.name = (TextView) cv.findViewById(R.id.name);
            h.logo = (ImageView) cv.findViewById(R.id.logo);
            cv.setTag(h);
        } else h = (H) cv.getTag();
        Channel c = items.get(pos);
        h.num.setText(String.valueOf(pos + 1));
        h.name.setText(c.name);
        h.name.setTextColor(c.url != null && c.url.equals(current) ? 0xFFFFC21A : 0xFFFFFFFF);
        ImageLoader.load(h.logo, c.logo);
        return cv;
    }
}

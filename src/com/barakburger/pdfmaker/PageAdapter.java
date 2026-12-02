package com.barakburger.pdfmaker;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.TextView;

import java.util.List;

/** The thumbnail grid: one cell per page, numbered in the order they will be written. */
final class PageAdapter extends BaseAdapter {

    interface Listener {
        void onRemove(int position);
    }

    private final LayoutInflater inflater;
    private final List<Page> pages;
    private final Listener listener;

    PageAdapter(Context ctx, List<Page> pages, Listener listener) {
        this.inflater = LayoutInflater.from(ctx);
        this.pages = pages;
        this.listener = listener;
    }

    @Override
    public int getCount() {
        return pages.size();
    }

    @Override
    public Page getItem(int position) {
        return pages.get(position);
    }

    @Override
    public long getItemId(int position) {
        return position;
    }

    @Override
    public View getView(int position, View reused, ViewGroup parent) {
        View view = reused != null ? reused : inflater.inflate(R.layout.item_page, parent, false);
        Page page = pages.get(position);

        ImageView thumb = view.findViewById(R.id.thumb);
        if (page.thumbnail != null) {
            thumb.setImageBitmap(page.thumbnail);
        } else {
            thumb.setImageDrawable(null);
        }

        TextView badge = view.findViewById(R.id.badge);
        badge.setText(page.broken ? "!" : String.valueOf(position + 1));

        final int index = position;
        view.findViewById(R.id.remove).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                listener.onRemove(index);
            }
        });
        return view;
    }
}

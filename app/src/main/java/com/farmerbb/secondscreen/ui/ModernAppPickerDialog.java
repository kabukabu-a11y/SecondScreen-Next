/* Copyright 2026 kabukabu (fork additions)
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.farmerbb.secondscreen.ui;

import android.app.Dialog;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.DisplayMetrics;
import android.util.LruCache;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.farmerbb.secondscreen.R;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

// Modern searchable app/IME/launcher picker dialog inspired by OriginOS-MEMC's
// rounded bottom-sheet aesthetic. Uses RecyclerView + async LRU icon cache so
// 200+ apps scroll smoothly at 60fps.
public final class ModernAppPickerDialog {

    public static final class Item {
        public final String id;
        public final String label;
        public final String subtitle;
        public final String iconPkg;
        public final boolean isNone;

        public Item(String id, String label, String subtitle, String iconPkg, boolean isNone) {
            this.id = id;
            this.label = label != null ? label : id;
            this.subtitle = subtitle != null ? subtitle : "";
            this.iconPkg = iconPkg;
            this.isNone = isNone;
        }
    }

    public interface SingleCallback {
        void onSelected(Item item);
    }

    public interface MultiCallback {
        void onConfirmed(List<String> selectedIds);
    }

    private ModernAppPickerDialog() {}

    public static void showSingle(Context context, String title, List<Item> items,
                                  String currentSelectedId, SingleCallback callback) {
        showInternal(context, title, items, false, currentSelectedId, null, callback, null);
    }

    public static void showMulti(Context context, String title, List<Item> items,
                                 List<String> currentSelectedIds, MultiCallback callback) {
        showInternal(context, title, items, true, null, currentSelectedIds, null, callback);
    }

    private static void showInternal(Context context, String title, List<Item> allItems,
                                     boolean multi, String singleSelectedId,
                                     List<String> multiSelectedIds,
                                     SingleCallback singleCallback, MultiCallback multiCallback) {
        final UiStyle.Palette pal = UiStyle.palette(context);
        final Dialog dialog = new Dialog(context);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        final Set<String> selectedSet = new HashSet<>();
        if (multi && multiSelectedIds != null) {
            selectedSet.addAll(multiSelectedIds);
        } else if (!multi && singleSelectedId != null) {
            selectedSet.add(singleSelectedId);
        }

        final LruCache<String, Drawable> iconCache = new LruCache<>(160);
        final ExecutorService iconExecutor = Executors.newFixedThreadPool(2, r -> {
            Thread t = new Thread(r, "AppPickerIcon");
            t.setDaemon(true);
            return t;
        });
        final Handler mainHandler = new Handler(Looper.getMainLooper());
        final PackageManager pm = context.getPackageManager();

        final boolean tvUi = UiStyle.isTvUi(context);
        LinearLayout sheet = new LinearLayout(context);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setBackground(UiStyle.roundBg(context, pal.card, 28, UiStyle.alpha(pal.outline, 90)));
        int p20 = UiStyle.dp(context, tvUi ? 24 : 20);
        int p16 = UiStyle.dp(context, tvUi ? 20 : 16);
        int p12 = UiStyle.dp(context, 12);
        sheet.setPadding(p20, UiStyle.dp(context, 12), p20, p16);

        // Grab handle
        View handle = new View(context);
        handle.setBackground(UiStyle.roundBg(context, UiStyle.alpha(pal.outline, 150), 3, 0));
        LinearLayout.LayoutParams handleLp = new LinearLayout.LayoutParams(
                UiStyle.dp(context, 40), UiStyle.dp(context, 5));
        handleLp.gravity = Gravity.CENTER_HORIZONTAL;
        handleLp.bottomMargin = UiStyle.dp(context, 14);
        sheet.addView(handle, handleLp);

        // Title + count pill row
        LinearLayout headerRow = new LinearLayout(context);
        headerRow.setOrientation(LinearLayout.HORIZONTAL);
        headerRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView titleView = new TextView(context);
        titleView.setText(title);
        titleView.setTextSize(tvUi ? 21f : 19f);
        titleView.setTypeface(Typeface.DEFAULT_BOLD);
        titleView.setTextColor(pal.text);
        headerRow.addView(titleView, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final TextView countBadge = new TextView(context);
        countBadge.setTextSize(tvUi ? 14f : 12f);
        countBadge.setTypeface(Typeface.DEFAULT_BOLD);
        countBadge.setTextColor(pal.onPrimaryContainer);
        countBadge.setBackground(UiStyle.roundBg(context, pal.primaryContainer, 24, 0));
        countBadge.setPadding(UiStyle.dp(context, 10), UiStyle.dp(context, 4),
                UiStyle.dp(context, 10), UiStyle.dp(context, 4));
        if (multi) {
            countBadge.setText(context.getString(R.string.ui_selected_count, selectedSet.size()));
            headerRow.addView(countBadge);
        }
        LinearLayout.LayoutParams headerLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        headerLp.bottomMargin = p12;
        sheet.addView(headerRow, headerLp);

        // Search pill
        LinearLayout searchWrap = new LinearLayout(context);
        searchWrap.setOrientation(LinearLayout.HORIZONTAL);
        searchWrap.setGravity(Gravity.CENTER_VERTICAL);
        searchWrap.setBackground(UiStyle.roundBg(context, pal.cardAlt, 24, 0));
        searchWrap.setPadding(UiStyle.dp(context, 14), UiStyle.dp(context, 4),
                UiStyle.dp(context, 10), UiStyle.dp(context, 4));

        ImageView searchIcon = new ImageView(context);
        searchIcon.setImageResource(R.drawable.ic_search_modern);
        searchIcon.setColorFilter(pal.textSub);
        searchWrap.addView(searchIcon, new LinearLayout.LayoutParams(
                UiStyle.dp(context, 20), UiStyle.dp(context, 20)));

        final EditText searchInput = new EditText(context);
        searchInput.setHint(R.string.ui_search_hint);
        searchInput.setHintTextColor(pal.textSub);
        searchInput.setTextColor(pal.text);
        searchInput.setTextSize(tvUi ? 17f : 15f);
        searchInput.setBackground(null);
        searchInput.setSingleLine(true);
        searchInput.setPadding(UiStyle.dp(context, 10), UiStyle.dp(context, 8),
                UiStyle.dp(context, 8), UiStyle.dp(context, 8));
        searchWrap.addView(searchInput, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final ImageView clearBtn = new ImageView(context);
        clearBtn.setImageResource(R.drawable.ic_close_modern);
        clearBtn.setColorFilter(pal.textSub);
        clearBtn.setFocusable(true);
        clearBtn.setFocusableInTouchMode(false);
        clearBtn.setBackground(UiStyle.focusableCardBg(context, pal, Color.TRANSPARENT, 16, 0));
        clearBtn.setVisibility(View.GONE);
        clearBtn.setPadding(UiStyle.dp(context, 6), UiStyle.dp(context, 6),
                UiStyle.dp(context, 6), UiStyle.dp(context, 6));
        clearBtn.setOnClickListener(v -> searchInput.setText(""));
        searchWrap.addView(clearBtn, new LinearLayout.LayoutParams(
                UiStyle.dp(context, 32), UiStyle.dp(context, 32)));

        LinearLayout.LayoutParams searchLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        searchLp.bottomMargin = UiStyle.dp(context, 10);
        sheet.addView(searchWrap, searchLp);

        // Multi-select filter chips (All / Selected / Clear)
        final boolean[] onlySelected = {false};
        final TextView chipAll = makeChip(context, pal, context.getString(R.string.ui_filter_all), true);
        final TextView chipSelected = makeChip(context, pal, context.getString(R.string.ui_filter_selected), false);
        final TextView chipClear = makeChip(context, pal, context.getString(R.string.ui_clear_selection), false);
        if (multi) {
            LinearLayout chipRow = new LinearLayout(context);
            chipRow.setOrientation(LinearLayout.HORIZONTAL);
            chipRow.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            clp.setMarginEnd(UiStyle.dp(context, 8));
            chipRow.addView(chipAll, clp);
            LinearLayout.LayoutParams clp2 = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            chipRow.addView(chipSelected, clp2);
            View spacer = new View(context);
            chipRow.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));
            chipRow.addView(chipClear);
            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rowLp.bottomMargin = UiStyle.dp(context, 10);
            sheet.addView(chipRow, rowLp);
        }

        // Empty state text
        final TextView emptyView = new TextView(context);
        emptyView.setText(R.string.ui_no_matches);
        emptyView.setTextColor(pal.textSub);
        emptyView.setTextSize(tvUi ? 16.5f : 14f);
        emptyView.setGravity(Gravity.CENTER);
        emptyView.setPadding(0, UiStyle.dp(context, 28), 0, UiStyle.dp(context, 28));
        emptyView.setVisibility(View.GONE);

        // RecyclerView
        final RecyclerView recycler = new RecyclerView(context);
        recycler.setLayoutManager(new LinearLayoutManager(context));
        recycler.setOverScrollMode(View.OVER_SCROLL_NEVER);
        recycler.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        DisplayMetrics dm = context.getResources().getDisplayMetrics();
        int listHeight = tvUi
                ? Math.min(UiStyle.dp(context, 520), (int) (dm.heightPixels * 0.60f))
                : Math.min(UiStyle.dp(context, 420), (int) (dm.heightPixels * 0.50f));
        final PickerAdapter adapter = new PickerAdapter(
                context, pal, tvUi, multi, selectedSet, pm, iconCache, iconExecutor, mainHandler,
                item -> {
                    if (multi) {
                        if (selectedSet.contains(item.id))
                            selectedSet.remove(item.id);
                        else
                            selectedSet.add(item.id);
                        countBadge.setText(context.getString(R.string.ui_selected_count, selectedSet.size()));
                    } else {
                        if (singleCallback != null)
                            singleCallback.onSelected(item);
                        dialog.dismiss();
                    }
                });
        recycler.setAdapter(adapter);
        sheet.addView(emptyView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, listHeight));
        sheet.addView(recycler, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, listHeight));

        final Runnable applyFilter = () -> {
            String q = searchInput.getText().toString().trim().toLowerCase(Locale.ROOT);
            clearBtn.setVisibility(q.isEmpty() ? View.GONE : View.VISIBLE);
            List<Item> filtered = new ArrayList<>();
            for (Item it : allItems) {
                if (onlySelected[0] && !selectedSet.contains(it.id))
                    continue;
                if (!q.isEmpty()) {
                    boolean matchLabel = it.label.toLowerCase(Locale.ROOT).contains(q);
                    boolean matchSub = it.subtitle.toLowerCase(Locale.ROOT).contains(q);
                    boolean matchId = it.id.toLowerCase(Locale.ROOT).contains(q);
                    if (!matchLabel && !matchSub && !matchId)
                        continue;
                }
                filtered.add(it);
            }
            adapter.submit(filtered);
            boolean isEmpty = filtered.isEmpty();
            emptyView.setVisibility(isEmpty ? View.VISIBLE : View.GONE);
            recycler.setVisibility(isEmpty ? View.GONE : View.VISIBLE);
        };

        chipAll.setOnClickListener(v -> {
            onlySelected[0] = false;
            styleChip(context, pal, chipAll, true);
            styleChip(context, pal, chipSelected, false);
            applyFilter.run();
        });
        chipSelected.setOnClickListener(v -> {
            onlySelected[0] = true;
            styleChip(context, pal, chipAll, false);
            styleChip(context, pal, chipSelected, true);
            applyFilter.run();
        });
        chipClear.setOnClickListener(v -> {
            selectedSet.clear();
            countBadge.setText(context.getString(R.string.ui_selected_count, 0));
            adapter.notifyDataSetChanged();
            if (onlySelected[0])
                applyFilter.run();
        });

        searchInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {}

            @Override
            public void afterTextChanged(Editable s) {
                applyFilter.run();
            }
        });

        // Bottom buttons
        LinearLayout btnRow = new LinearLayout(context);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setGravity(Gravity.END);
        LinearLayout.LayoutParams btnRowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        btnRowLp.topMargin = p12;

        Button cancelBtn = makeDialogButton(context, pal, context.getString(R.string.action_cancel), false);
        cancelBtn.setOnClickListener(v -> dialog.dismiss());
        btnRow.addView(cancelBtn, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        if (multi) {
            Button okBtn = makeDialogButton(context, pal, context.getString(R.string.action_ok), true);
            LinearLayout.LayoutParams okLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            okLp.setMarginStart(UiStyle.dp(context, 8));
            okBtn.setOnClickListener(v -> {
                List<String> out = new ArrayList<>();
                for (Item it : allItems) {
                    if (selectedSet.contains(it.id))
                        out.add(it.id);
                }
                if (multiCallback != null)
                    multiCallback.onConfirmed(out);
                dialog.dismiss();
            });
            btnRow.addView(okBtn, okLp);
        }
        sheet.addView(btnRow, btnRowLp);

        applyFilter.run();
        dialog.setContentView(sheet);
        dialog.setOnDismissListener(d -> iconExecutor.shutdownNow());

        Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            int swDp = context.getResources().getConfiguration().smallestScreenWidthDp;
            int width = tvUi
                    ? Math.min(UiStyle.dp(context, 680), (int) (dm.widthPixels * 0.88f))
                    : (swDp >= 600
                        ? Math.min(UiStyle.dp(context, 560), (int) (dm.widthPixels * 0.85f))
                        : (int) (dm.widthPixels * 0.94f));
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.width = width;
            lp.height = WindowManager.LayoutParams.WRAP_CONTENT;
            lp.gravity = (tvUi ? Gravity.CENTER : Gravity.BOTTOM) | Gravity.CENTER_HORIZONTAL;
            lp.y = tvUi ? 0 : UiStyle.dp(context, 16);
            w.setAttributes(lp);
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }

        // Smooth bottom entrance
        sheet.setAlpha(0f);
        sheet.setTranslationY(UiStyle.dp(context, 28));
        dialog.show();
        if (tvUi) {
            recycler.post(() -> {
                if (adapter.getItemCount() > 0) {
                    RecyclerView.ViewHolder vh = recycler.findViewHolderForAdapterPosition(0);
                    if (vh != null)
                        vh.itemView.requestFocus();
                    else
                        recycler.requestFocus();
                } else {
                    cancelBtn.requestFocus();
                }
            });
        }
        sheet.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(240)
                .setInterpolator(new DecelerateInterpolator(1.6f))
                .start();
    }

    private static TextView makeChip(Context context, UiStyle.Palette pal, String text, boolean active) {
        TextView chip = new TextView(context);
        chip.setText(text);
        chip.setTextSize(UiStyle.isTvUi(context) ? 14.5f : 12.5f);
        chip.setFocusable(true);
        chip.setFocusableInTouchMode(false);
        chip.setPadding(UiStyle.dp(context, 12), UiStyle.dp(context, 6),
                UiStyle.dp(context, 12), UiStyle.dp(context, 6));
        styleChip(context, pal, chip, active);
        UiStyle.attachPressScale(chip);
        UiStyle.attachFocusScale(chip);
        return chip;
    }

    private static void styleChip(Context context, UiStyle.Palette pal, TextView chip, boolean active) {
        if (active) {
            chip.setTypeface(Typeface.DEFAULT_BOLD);
            chip.setTextColor(pal.onPrimaryContainer);
            chip.setBackground(UiStyle.focusableCardBg(context, pal, pal.primaryContainer, 20, 0));
        } else {
            chip.setTypeface(Typeface.DEFAULT);
            chip.setTextColor(pal.textSub);
            chip.setBackground(UiStyle.focusableCardBg(context, pal, pal.cardAlt, 20,
                    UiStyle.alpha(pal.outline, 80)));
        }
    }

    private static Button makeDialogButton(Context context, UiStyle.Palette pal, String text, boolean primary) {
        boolean tvUi = UiStyle.isTvUi(context);
        Button b = new Button(context);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(tvUi ? 16.5f : 14.5f);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setStateListAnimator(null);
        int minH = UiStyle.dp(context, tvUi ? 50 : 44);
        b.setMinHeight(minH);
        b.setMinimumHeight(minH);
        b.setPadding(UiStyle.dp(context, 20), 0, UiStyle.dp(context, 20), 0);
        if (primary) {
            b.setTextColor(pal.onPrimary);
            b.setBackground(UiStyle.focusableRippleBg(context, pal.primary, 16, 0,
                    pal.onPrimaryContainer, UiStyle.blend(pal.primary, Color.BLACK, 0.14f),
                    UiStyle.alpha(Color.WHITE, 64)));
        } else {
            b.setTextColor(pal.primary);
            b.setBackground(UiStyle.focusableCardBg(context, pal, Color.TRANSPARENT, 16,
                    UiStyle.alpha(pal.outline, 130)));
        }
        UiStyle.attachPressScale(b);
        UiStyle.attachFocusScale(b);
        return b;
    }

    private static final class PickerAdapter extends RecyclerView.Adapter<PickerAdapter.VH> {
        interface OnRowClick {
            void onClick(Item item);
        }

        private final Context context;
        private final UiStyle.Palette pal;
        private final boolean tvUi;
        private final boolean multi;
        private final Set<String> selected;
        private final PackageManager pm;
        private final LruCache<String, Drawable> iconCache;
        private final ExecutorService iconExecutor;
        private final Handler mainHandler;
        private final OnRowClick listener;
        private final List<Item> items = new ArrayList<>();
        private int lastAnimatedPos = -1;

        PickerAdapter(Context context, UiStyle.Palette pal, boolean tvUi, boolean multi,
                      Set<String> selected, PackageManager pm, LruCache<String, Drawable> iconCache,
                      ExecutorService iconExecutor, Handler mainHandler, OnRowClick listener) {
            this.context = context;
            this.pal = pal;
            this.tvUi = tvUi;
            this.multi = multi;
            this.selected = selected;
            this.pm = pm;
            this.iconCache = iconCache;
            this.iconExecutor = iconExecutor;
            this.mainHandler = mainHandler;
            this.listener = listener;
        }

        void submit(List<Item> newItems) {
            items.clear();
            items.addAll(newItems);
            lastAnimatedPos = -1;
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            LinearLayout row = new LinearLayout(context);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setFocusable(true);
            row.setFocusableInTouchMode(false);
            RecyclerView.LayoutParams rowLp = new RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rowLp.bottomMargin = UiStyle.dp(context, tvUi ? 10 : 8);
            row.setLayoutParams(rowLp);
            int hp = UiStyle.dp(context, tvUi ? 16 : 12);
            int vp = UiStyle.dp(context, tvUi ? 13 : 10);
            row.setPadding(hp, vp, hp, vp);

            ImageView icon = new ImageView(context);
            icon.setBackground(UiStyle.roundBg(context, pal.cardAlt, 12, 0));
            icon.setClipToOutline(true);
            icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
            int iconSize = UiStyle.dp(context, tvUi ? 48 : 40);
            row.addView(icon, new LinearLayout.LayoutParams(iconSize, iconSize));

            LinearLayout texts = new LinearLayout(context);
            texts.setOrientation(LinearLayout.VERTICAL);
            texts.setPadding(UiStyle.dp(context, 12), 0, UiStyle.dp(context, 8), 0);

            TextView title = new TextView(context);
            title.setTextSize(tvUi ? 17.5f : 15f);
            title.setTypeface(Typeface.DEFAULT_BOLD);
            title.setMaxLines(1);
            title.setEllipsize(TextUtils.TruncateAt.END);
            texts.addView(title);

            TextView sub = new TextView(context);
            sub.setTextSize(tvUi ? 13.5f : 11.5f);
            sub.setMaxLines(1);
            sub.setEllipsize(TextUtils.TruncateAt.END);
            texts.addView(sub);

            row.addView(texts, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            ImageView check = new ImageView(context);
            check.setImageResource(R.drawable.ic_check_circle_modern);
            check.setColorFilter(pal.primary);
            int checkSize = UiStyle.dp(context, tvUi ? 24 : 22);
            row.addView(check, new LinearLayout.LayoutParams(checkSize, checkSize));

            UiStyle.attachPressScale(row);
            UiStyle.attachFocusScale(row);
            return new VH(row, icon, title, sub, check);
        }

        @Override
        public void onBindViewHolder(@NonNull VH h, int position) {
            final Item item = items.get(position);
            final boolean isSel = selected.contains(item.id);

            h.title.setText(item.label);
            h.title.setTextColor(isSel ? pal.onPrimaryContainer : pal.text);
            if (item.subtitle.isEmpty()) {
                h.sub.setVisibility(View.GONE);
            } else {
                h.sub.setVisibility(View.VISIBLE);
                h.sub.setText(item.subtitle);
                h.sub.setTextColor(isSel ? UiStyle.alpha(pal.onPrimaryContainer, 190) : pal.textSub);
            }

            h.row.setBackground(UiStyle.focusableCardBg(
                    context, pal,
                    isSel ? pal.primaryContainer : pal.cardAlt,
                    16,
                    isSel ? UiStyle.alpha(pal.primary, 130) : 0));
            h.check.setVisibility(isSel ? View.VISIBLE : View.INVISIBLE);

            // Async icon load with cache + tag guard against recycle flicker
            h.icon.setTag(item.iconPkg);
            if (item.isNone || TextUtils.isEmpty(item.iconPkg)) {
                h.icon.setImageResource(R.drawable.ic_close_modern);
                h.icon.setColorFilter(pal.textSub);
                int pad = UiStyle.dp(context, 9);
                h.icon.setPadding(pad, pad, pad, pad);
            } else {
                h.icon.setColorFilter(null);
                h.icon.setPadding(0, 0, 0, 0);
                Drawable cached = iconCache.get(item.iconPkg);
                if (cached != null) {
                    h.icon.setImageDrawable(cached);
                } else {
                    h.icon.setImageDrawable(null);
                    final String pkg = item.iconPkg;
                    try {
                        iconExecutor.execute(() -> {
                            Drawable loaded = null;
                            try {
                                loaded = pm.getApplicationIcon(pkg);
                            } catch (Throwable ignored) {}
                            if (loaded != null) {
                                iconCache.put(pkg, loaded);
                                final Drawable finalLoaded = loaded;
                                mainHandler.post(() -> {
                                    if (pkg.equals(h.icon.getTag()))
                                        h.icon.setImageDrawable(finalLoaded);
                                });
                            }
                        });
                    } catch (Throwable ignored) {}
                }
            }

            h.row.setOnClickListener(v -> {
                listener.onClick(item);
                if (multi) {
                    int pos = h.getBindingAdapterPosition();
                    if (pos != RecyclerView.NO_POSITION)
                        notifyItemChanged(pos);
                }
            });

            if (position > lastAnimatedPos && position < 8) {
                lastAnimatedPos = position;
                h.row.setAlpha(0f);
                h.row.setTranslationY(UiStyle.dp(context, 10));
                h.row.animate()
                        .alpha(1f)
                        .translationY(0f)
                        .setStartDelay(position * 20L)
                        .setDuration(180)
                        .setInterpolator(new DecelerateInterpolator())
                        .start();
            } else {
                h.row.setAlpha(1f);
                h.row.setTranslationY(0f);
            }
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        static final class VH extends RecyclerView.ViewHolder {
            final View row;
            final ImageView icon;
            final TextView title;
            final TextView sub;
            final ImageView check;

            VH(View row, ImageView icon, TextView title, TextView sub, ImageView check) {
                super(row);
                this.row = row;
                this.icon = icon;
                this.title = title;
                this.sub = sub;
                this.check = check;
            }
        }
    }
}

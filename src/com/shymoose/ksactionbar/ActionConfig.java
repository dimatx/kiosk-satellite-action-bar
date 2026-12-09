// SPDX-License-Identifier: Apache-2.0
package com.shymoose.ksactionbar;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The validated configuration, built from the plugin's KS settings. */
final class ActionConfig {
    /** Matches Kiosk Satellite's limit of 16 live entities per plugin. */
    static final int MAX_ITEMS = 16;
    static final int INSET = 12;

    enum Edge { RIGHT, LEFT, TOP, BOTTOM }

    /** Whether the bar can shrink to a tab at its edge, and how it starts. */
    enum Collapse { OFF, START_OPEN, START_COLLAPSED }

    final Edge edge;
    /** A rail against the left or right edge. */
    final boolean vertical;
    final boolean labels;
    final float scale;
    final float opacity;
    final Collapse collapse;
    /** Seconds without a tap before an open bar hides. 0 never does. */
    final int autoCollapse;
    final boolean makeRoom;
    final List<String> hideOn;
    /** Kiosk screens, as navigation.view names them, where the bar stays hidden. */
    final java.util.Set<String> hideScreens;
    /** Hide the bar while a native dashboard shows a popup or more info dialog. */
    final boolean hideDialogs;
    /** Show the bar only over camera views, instead of everywhere except the Hide the bar on pages and screens. */
    final boolean cameraOnly;
    /** The one camera view a camera-only bar shows over, or empty for any camera view. */
    final String cameraView;
    final List<ActionItem> items;
    /** One line per row that could not be used. */
    final List<String> problems;

    private ActionConfig(Edge edge, boolean labels, float scale, float opacity, Collapse collapse, int autoCollapse,
                         boolean makeRoom, List<String> hideOn, java.util.Set<String> hideScreens, boolean hideDialogs,
                         boolean cameraOnly, String cameraView, List<ActionItem> items, List<String> problems) {
        this.edge = edge;
        this.vertical = edge == Edge.LEFT || edge == Edge.RIGHT;
        this.labels = labels;
        this.scale = scale;
        this.opacity = opacity;
        this.collapse = collapse;
        this.autoCollapse = autoCollapse;
        this.makeRoom = makeRoom;
        this.hideOn = Collections.unmodifiableList(hideOn);
        this.hideScreens = Collections.unmodifiableSet(hideScreens);
        this.hideDialogs = hideDialogs;
        this.cameraOnly = cameraOnly;
        this.cameraView = cameraView;
        this.items = Collections.unmodifiableList(items);
        this.problems = Collections.unmodifiableList(problems);
    }

    static ActionConfig parse(Map<String, Object> settings) {
        String position = text(settings, "position");
        Edge edge = "Left".equals(position) ? Edge.LEFT : "Top".equals(position) ? Edge.TOP
            : "Bottom".equals(position) ? Edge.BOTTOM : Edge.RIGHT;
        boolean labels = !"Never".equals(text(settings, "labels"));
        float scale = 1f;
        String scaleText = text(settings, "scale").replace("%", "").trim();
        if (!scaleText.isEmpty()) {
            try { scale = Math.max(50, Math.min(200, Integer.parseInt(scaleText))) / 100f; } catch (NumberFormatException ignored) {}
        }
        float opacity = number(settings, "opacity", 20, 100, 100) / 100f;
        String collapseSetting = text(settings, "collapse");
        Collapse collapse = "Off".equals(collapseSetting) ? Collapse.OFF
            : "Start hidden".equals(collapseSetting) ? Collapse.START_COLLAPSED : Collapse.START_OPEN;
        int autoCollapse = collapse == Collapse.OFF ? 0 : number(settings, "autoCollapse", 0, 3600, 0);
        List<String> hideOn = new ArrayList<>();
        for (Map<?, ?> row : ActionItem.rows(settings.get("hideOn"))) {
            String page = ActionItem.text(row, "page");
            if (!page.isEmpty()) hideOn.add(Paths.hideEntry(page));
        }
        List<ActionItem> items = new ArrayList<>();
        List<String> problems = new ArrayList<>();
        List<Map<?, ?>> rows = ActionItem.rows(settings.get("items"));
        for (int i = 0; i < rows.size() && items.size() < MAX_ITEMS; i++) {
            String label = ActionItem.text(rows.get(i), "label");
            String name = label.isEmpty() ? "Item " + (i + 1) : label;
            try {
                items.add(ActionItem.fromRow(rows.get(i)));
            } catch (IllegalArgumentException error) {
                problems.add(name + ": " + error.getMessage());
            }
        }
        boolean makeRoom = !Boolean.FALSE.equals(settings.get("makeRoom"));
        java.util.Set<String> hideScreens = new java.util.HashSet<>();
        for (int i = 0; i < SCREEN_SETTINGS.length; i += 2) {
            if (Boolean.TRUE.equals(settings.get(SCREEN_SETTINGS[i]))) hideScreens.add(SCREEN_SETTINGS[i + 1]);
        }
        boolean cameraOnly = "Only over camera views".equals(text(settings, "showMode"));
        return new ActionConfig(edge, labels, scale, opacity, collapse, autoCollapse, makeRoom, hideOn, hideScreens,
            !Boolean.FALSE.equals(settings.get("hideDialogs")), cameraOnly, text(settings, "cameraView"), items, problems);
    }

    /** Each Hide the bar on switch and the navigation.view name it stands for. */
    static final String[] SCREEN_SETTINGS = {
        "hideCameraViews", "camera", "hideCalendar", "calendar", "hideMusicLibrary", "music_library", "hideAlarms", "alarms",
        "hideAppLauncher", "app_launcher", "hideCallKiosk", "intercom", "hideNowPlaying", "now_playing",
        "hideOverlayPages", "overlay_page"};

    /** Whether the bar stays hidden while {@code view} is the screen on top. Null is unknown and never hides. */
    boolean hidesScreen(String view) {
        return view != null && hideScreens.contains(view);
    }

    /**
     * Whether the bar shows with {@code path} underneath and {@code view} on top, where {@code viewId} names a
     * camera view. Normally everywhere except the Hide the bar on pages and screens. A camera-only bar shows
     * over a camera view alone, whatever page is under it, and ignores Hide the bar on.
     */
    boolean shownOn(String path, String view, String viewId) {
        if (!cameraOnly) return visibleAt(path) && !hidesScreen(view);
        if (items.isEmpty() || !"camera".equals(view)) return false;
        return cameraView.isEmpty() || cameraView.equals(viewId);
    }

    /** Whether the bar belongs on {@code path}. It shows everywhere except the Hide the bar on pages. */
    boolean visibleAt(String path) {
        if (items.isEmpty()) return false;
        if (path == null) return true;
        String here = Paths.normalize(path);
        for (String page : hideOn) if (hides(page, here)) return false;
        return true;
    }

    /** The distinct entities the bar follows, in order. */
    Set<String> entities() {
        Set<String> entities = new LinkedHashSet<>();
        for (ActionItem item : items) entities.add(item.entity);
        return entities;
    }

    /**
     * Whether both configurations build the same views. Labels, icons and states are drawn into the
     * existing views, so only the shape of the bar counts here.
     */
    boolean sameShape(ActionConfig other) {
        return other != null && edge == other.edge && labels == other.labels && scale == other.scale
            && opacity == other.opacity && collapse == other.collapse && items.size() == other.items.size();
    }

    /** A page matches itself; an entry ending in /* also matches everything below it. */
    static boolean hides(String page, String here) {
        if (page.endsWith("/*")) {
            String base = page.substring(0, page.length() - 2);
            return here.equals(base) || here.startsWith(base + "/");
        }
        return page.equals(here);
    }
    private static int number(Map<String, Object> settings, String key, int min, int max, int fallback) {
        Object value = settings.get(key);
        return value instanceof Number ? Math.max(min, Math.min(max, ((Number) value).intValue())) : fallback;
    }

    private static String text(Map<String, Object> settings, String key) {
        Object value = settings.get(key);
        return value instanceof String ? ((String) value).trim() : "";
    }
}

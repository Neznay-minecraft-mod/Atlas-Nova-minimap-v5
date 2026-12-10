package jm;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;
import java.util.function.IntFunction;
import java.util.function.IntSupplier;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Красивое меню настроек: вкладки, переключатели, ползунки и живой предпросмотр справа. */
public final class SettingsMenu {
    private SettingsMenu() {}

    static final class Item {
        String label, tip;
        int type, min, max;      // type: 0 переключатель, 1 список, 2 ползунок
        IntSupplier get;
        IntConsumer set;
        IntFunction<String> fmt;
        int cx, cy, cw;          // область самого элемента управления (заполняется при рисовании)
    }

    static final String[] TABS = {"Миникарта", "Карта", "Метки", "Мобы"};
    static final List<List<Item>> ITEMS = new ArrayList<>();
    static final int[] ZSL = {2, 1, 0, 3}; // zoom <-> позиция ползунка (4 px, 3 px, 2 px, 1 px на блок)
    static int tab;
    static Item dragItem;
    static int px, py, pw, ph;
    static boolean preview;

    static Item toggle(String l, String tip, IntSupplier g, IntConsumer s) {
        Item i = new Item();
        i.label = l;
        i.tip = tip;
        i.type = 0;
        i.get = g;
        i.set = s;
        return i;
    }

    static Item cycle(String l, String tip, int min, int max, IntSupplier g, IntConsumer s, IntFunction<String> f) {
        Item i = toggle(l, tip, g, s);
        i.type = 1;
        i.min = min;
        i.max = max;
        i.fmt = f;
        return i;
    }

    static Item slider(String l, String tip, int min, int max, IntSupplier g, IntConsumer s, IntFunction<String> f) {
        Item i = cycle(l, tip, min, max, g, s, f);
        i.type = 2;
        return i;
    }

    static {
        List<Item> a = new ArrayList<>();
        a.add(toggle("Миникарта (клавиша K)", "Показывать миникарту на экране", () -> Cfg.mini ? 1 : 0, v -> Cfg.mini = v != 0));
        a.add(cycle("Форма", "Квадрат, круг или прямоугольник", 0, 2, () -> Cfg.shape, v -> Cfg.shape = v, v -> Cfg.SHAPES[v]));
        a.add(cycle("Положение", "В каком углу экрана миникарта", 0, 3, () -> Cfg.corner, v -> Cfg.corner = v, v -> Cfg.CORNERS[v]));
        a.add(cycle("Размер", "Размер миникарты на экране", 0, 2, () -> Cfg.size, v -> Cfg.size = v, v -> Cfg.SIZES[v]));
        a.add(slider("Масштаб", "Сколько пикселей на один блок: больше — ближе", 0, 3, () -> ZSL[Cfg.zoom], v -> Cfg.zoom = ZSL[v], v -> new String[] {"4 px/блок", "3 px/блок", "2 px/блок", "1 px/блок"}[v]));
        a.add(toggle("Координаты", "Координаты под миникартой", () -> Cfg.coords ? 1 : 0, v -> Cfg.coords = v != 0));
        ITEMS.add(a);
        List<Item> b = new ArrayList<>();
        b.add(cycle("Тип карты", "Обычная, древняя, тёмная, чертёж, ретро", 0, 4, () -> Cfg.type, v -> Cfg.type = v, v -> Cfg.TYPES[v]));
        b.add(toggle("Авто-скан", "Карта сама сканирует мир вокруг", () -> Cfg.scan ? 1 : 0, v -> Cfg.scan = v != 0));
        b.add(cycle("Радиус скана", "Сколько чанков вокруг сканировать", 0, 2, () -> Cfg.radius, v -> Cfg.radius = v, v -> Cfg.RADIUS[v]));
        b.add(toggle("Метки на карте", "Показывать метки на карте и миникарте", () -> Cfg.markers ? 1 : 0, v -> Cfg.markers = v != 0));
        b.add(toggle("Подписи меток", "Название рядом с меткой на карте", () -> Cfg.labels ? 1 : 0, v -> Cfg.labels = v != 0));
        ITEMS.add(b);
        List<Item> c = new ArrayList<>();
        c.add(toggle("Маяки в мире", "Луч, картинка и подпись метки в мире", () -> Cfg.beacons ? 1 : 0, v -> Cfg.beacons = v != 0));
        c.add(slider("Размер картинки", "Размер картинки метки в мире", 50, 300, () -> Cfg.iconSize, v -> Cfg.iconSize = v, v -> v + "%"));
        c.add(toggle("Картинки сквозь стены", "Картинка метки видна через блоки", () -> Cfg.iconThrough ? 1 : 0, v -> Cfg.iconThrough = v != 0));
        ITEMS.add(c);
        List<Item> d = new ArrayList<>();
        d.add(toggle("Показывать мобов", "Головы мобов на карте", () -> Cfg.mobs ? 1 : 0, v -> Cfg.mobs = v != 0));
        d.add(cycle("Макс. мобов", "Сколько ближайших мобов показывать", 0, 4, () -> Cfg.mobMax, v -> Cfg.mobMax = v, v -> Cfg.MOBMAX[v] == 0 ? "Выкл" : "" + Cfg.MOBMAX[v]));
        d.add(cycle("Размер голов", "Размер головы моба на карте", 0, 4, () -> Cfg.mobSize, v -> Cfg.mobSize = v, v -> Cfg.MOBSIZE[v] + " px"));
        ITEMS.add(d);
    }

    // ---------- тема: цвета меню лежат в config/atlasnova/menu_theme.txt и перечитываются на лету ----------
    static final java.util.LinkedHashMap<String, int[]> DEF = new java.util.LinkedHashMap<>();
    static final java.util.HashMap<String, String> NOTE = new java.util.HashMap<>();
    static final java.util.HashMap<String, Integer> T = new java.util.HashMap<>();
    static long themeLoaded;

    static void def(String k, long v, String note) {
        DEF.put(k, new int[] {(int) v});
        NOTE.put(k, note);
    }

    static {
        def("dim", 0x90000000L, "затемнение экрана за меню");
        def("panel_bg", 0xF0171A1FL, "фон окна меню");
        def("panel_frame", 0xFF000000L, "рамка окна и элементов");
        def("header_bg", 0xFF22262DL, "фон заголовка");
        def("accent", 0xFF2F6FB5L, "акцентная полоса под заголовком");
        def("title", 0xFFFFFFFFL, "цвет заголовка");
        def("tab_bg", 0xFF23272EL, "вкладка обычная");
        def("tab_hover", 0xFF343A44L, "вкладка под курсором");
        def("tab_selected", 0xFF2F6FB5L, "выбранная вкладка");
        def("tab_marker", 0xFFFFFFFFL, "полоска у выбранной вкладки");
        def("tab_text", 0xFFBFC5CEL, "текст вкладки");
        def("tab_text_sel", 0xFFFFFFFFL, "текст выбранной вкладки");
        def("row_bg", 0xFF21252CL, "фон строки настройки");
        def("row_hover", 0xFF2B3039L, "фон строки под курсором");
        def("text", 0xFFE6E9EEL, "название настройки");
        def("text_value", 0xFFFFFFFFL, "значение настройки");
        def("toggle_on", 0xFF3FA55BL, "переключатель включён");
        def("toggle_off", 0xFF4B5058L, "переключатель выключен");
        def("toggle_knob", 0xFFFFFFFFL, "кружок переключателя");
        def("box_bg", 0xFF2E343DL, "кнопка выбора из списка");
        def("box_hover", 0xFF3A414CL, "кнопка выбора под курсором");
        def("arrow", 0xFF7FB6FFL, "стрелки < > у списка");
        def("slider_track", 0xFF3A414CL, "дорожка ползунка");
        def("slider_fill", 0xFF2F6FB5L, "заполненная часть ползунка");
        def("knob", 0xFFD7DCE3L, "ручка ползунка");
        def("knob_drag", 0xFFFFFFFFL, "ручка ползунка при перетаскивании");
        def("tip", 0xFF9FB0C8L, "подсказки и подписи предпросмотра");
        def("tip_dim", 0xFF6F7886L, "нижняя строка помощи");
        def("preview_bg", 0xFF11141AL, "фон окна предпросмотра");
    }

    static int c(String k) {
        Integer i = T.get(k);
        return i == null ? 0xFFFF00FF : i;
    }

    static String hex(int v) {
        return (v >>> 24) == 0xFF ? String.format("#%06X", v & 0xFFFFFF) : String.format("#%08X", v);
    }

    static int parseColor(String s, int def) {
        try {
            s = s.trim();
            if (s.startsWith("#")) s = s.substring(1);
            else if (s.startsWith("0x") || s.startsWith("0X")) s = s.substring(2);
            long v = Long.parseLong(s, 16);
            if (s.length() <= 6) v |= 0xFF000000L;
            return (int) v;
        } catch (Exception e) {
            return def;
        }
    }

    /** Читает тему; если файла нет — создаёт его со значениями по умолчанию. */
    static void loadTheme() {
        themeLoaded = System.currentTimeMillis();
        T.clear();
        for (java.util.Map.Entry<String, int[]> e : DEF.entrySet()) T.put(e.getKey(), e.getValue()[0]);
        try {
            java.nio.file.Path f = Cfg.DIR.resolve("menu_theme.txt");
            if (!java.nio.file.Files.exists(f)) {
                java.nio.file.Files.createDirectories(Cfg.DIR);
                StringBuilder sb = new StringBuilder();
                sb.append("; Atlas Nova — цвета меню настроек.\n; Формат: имя = #RRGGBB или #AARRGGBB (AA — прозрачность, FF — непрозрачно).\n; Файл перечитывается каждую секунду: меняй и сразу смотри в игре. Удали строку — вернётся цвет по умолчанию.\n\n");
                for (java.util.Map.Entry<String, int[]> e : DEF.entrySet()) {
                    sb.append(String.format("%-14s = %-10s ; %s\n", e.getKey(), hex(e.getValue()[0]), NOTE.get(e.getKey())));
                }
                java.nio.file.Files.writeString(f, sb.toString(), java.nio.charset.StandardCharsets.UTF_8);
                return;
            }
            for (String line : java.nio.file.Files.readAllLines(f, java.nio.charset.StandardCharsets.UTF_8)) {
                int cut = line.indexOf(';');
                if (cut >= 0) line = line.substring(0, cut);
                int eq = line.indexOf('=');
                if (eq < 0) continue;
                String k = line.substring(0, eq).trim();
                if (!DEF.containsKey(k)) continue;
                T.put(k, parseColor(line.substring(eq + 1), DEF.get(k)[0]));
            }
        } catch (Throwable e) {
            // остаются цвета по умолчанию
        }
    }

    static void layout(int sw, int sh) {
        pw = Math.min(sw - 16, 430);
        ph = Math.min(sh - 16, 250);
        preview = pw >= 360;
        px = (sw - pw) / 2;
        py = (sh - ph) / 2;
    }

    static int listX() {
        return px + 100;
    }

    static int listW() {
        return pw - 100 - 8 - (preview ? 136 : 0);
    }

    public static void draw(GuiGraphicsExtractor g, int mx, int my, int sw, int sh) {
        layout(sw, sh);
        if (System.currentTimeMillis() - themeLoaded > 1000) loadTheme();
        g.fill(0, 0, sw, sh, c("dim"));
        g.fill(px, py, px + pw, py + ph, c("panel_bg"));
        Fx.frame(g, px, py, pw, ph, c("panel_frame"));
        g.fill(px, py, px + pw, py + 22, c("header_bg"));
        g.fill(px, py + 22, px + pw, py + 24, c("accent"));
        Fx.ts(g, "Atlas Nova — настройки", px + 10, py + 7, c("title"));
        // вкладки
        for (int i = 0; i < TABS.length; i++) {
            int ty = py + 32 + i * 28;
            boolean hov = mx >= px + 8 && mx < px + 92 && my >= ty && my < ty + 24;
            g.fill(px + 8, ty, px + 92, ty + 24, i == tab ? c("tab_selected") : hov ? c("tab_hover") : c("tab_bg"));
            if (i == tab) g.fill(px + 8, ty, px + 11, ty + 24, c("tab_marker"));
            Fx.t(g, TABS[i], px + 18, ty + 8, i == tab ? c("tab_text_sel") : c("tab_text"));
        }
        // элементы
        List<Item> list = ITEMS.get(tab);
        String tip = null;
        int lx = listX(), lw = listW();
        for (int j = 0; j < list.size(); j++) {
            Item it = list.get(j);
            int ry = py + 32 + j * 30;
            boolean hov = mx >= lx && mx < lx + lw && my >= ry && my < ry + 26;
            g.fill(lx, ry, lx + lw, ry + 26, hov ? c("row_hover") : c("row_bg"));
            Fx.t(g, it.label, lx + 8, ry + 9, c("text"));
            it.cw = it.type == 0 ? 34 : it.type == 1 ? 110 : 120;
            it.cx = lx + lw - it.cw - 8;
            it.cy = ry + 5;
            drawControl(g, it, mx, my);
            if (hov) tip = it.tip;
        }
        if (tip != null) Fx.t(g, tip, px + 10, py + ph - 14, c("tip"));
        else Fx.t(g, "Esc — закрыть. Изменения сохраняются сразу.", px + 10, py + ph - 14, c("tip_dim"));
        if (preview) drawPreview(g, px + pw - 128, py + 32, 120, ph - 56);
    }

    static void drawControl(GuiGraphicsExtractor g, Item it, int mx, int my) {
        int v = it.get.getAsInt();
        if (it.type == 0) {
            boolean on = v != 0;
            g.fill(it.cx, it.cy + 3, it.cx + 34, it.cy + 17, on ? c("toggle_on") : c("toggle_off"));
            Fx.frame(g, it.cx, it.cy + 3, 34, 14, c("panel_frame"));
            int kx = on ? it.cx + 21 : it.cx + 1;
            g.fill(kx, it.cy + 4, kx + 12, it.cy + 16, c("toggle_knob"));
        } else if (it.type == 1) {
            boolean hov = mx >= it.cx && mx < it.cx + it.cw && my >= it.cy && my < it.cy + 18;
            g.fill(it.cx, it.cy + 1, it.cx + it.cw, it.cy + 17, hov ? c("box_hover") : c("box_bg"));
            Fx.frame(g, it.cx, it.cy + 1, it.cw, 16, c("panel_frame"));
            Fx.t(g, "<", it.cx + 5, it.cy + 5, c("arrow"));
            Fx.t(g, ">", it.cx + it.cw - 11, it.cy + 5, c("arrow"));
            String s = it.fmt.apply(v);
            Fx.t(g, s, it.cx + (it.cw - Fx.w(s)) / 2, it.cy + 5, c("text_value"));
        } else {
            int tw = it.cw - 44;
            g.fill(it.cx, it.cy + 8, it.cx + tw, it.cy + 12, c("slider_track"));
            int fill = (int) ((v - it.min) / (double) (it.max - it.min) * tw);
            g.fill(it.cx, it.cy + 8, it.cx + fill, it.cy + 12, c("slider_fill"));
            Fx.frame(g, it.cx, it.cy + 8, tw, 4, c("panel_frame"));
            g.fill(it.cx + fill - 3, it.cy + 3, it.cx + fill + 3, it.cy + 17, dragItem == it ? c("knob_drag") : c("knob"));
            Fx.frame(g, it.cx + fill - 3, it.cy + 3, 6, 14, c("panel_frame"));
            String s = it.fmt.apply(v);
            Fx.t(g, s, it.cx + tw + 6, it.cy + 5, c("text_value"));
        }
    }

    // ---------- предпросмотр ----------
    static void drawPreview(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        g.fill(x, y, x + w, y + h, c("preview_bg"));
        Fx.frame(g, x, y, w, h, c("panel_frame"));
        Fx.t(g, "Предпросмотр", x + 6, y + 5, c("tip"));
        int ax = x + 6, ay = y + 20, aw = w - 12, ah = 66;
        if (tab == 0) {
            g.fill(ax, ay, ax + aw, ay + ah, 0xFF3D5C2E);
            g.fill(ax, ay + ah / 2, ax + aw, ay + ah, 0xFF2D6AA8);
            int s = new int[] {16, 22, 28}[Cfg.size];
            int mw = Cfg.shape == 2 ? s * 3 / 2 : s, mh = Cfg.shape == 2 ? s * 2 / 3 : s;
            int mxp = (Cfg.corner == 0 || Cfg.corner == 2) ? ax + 3 : ax + aw - mw - 3;
            int myp = Cfg.corner < 2 ? ay + 3 : ay + ah - mh - 3;
            if (Cfg.shape == 1) {
                for (int j = 0; j < mh; j++) {
                    double dy = (j + 0.5 - mh / 2.0) / (mh / 2.0);
                    int half = (int) Math.round(Math.sqrt(Math.max(0, 1 - dy * dy)) * mw / 2.0);
                    g.fill(mxp + mw / 2 - half, myp + j, mxp + mw / 2 + half, myp + j + 1, 0xFFE6E9EE);
                }
            } else {
                g.fill(mxp, myp, mxp + mw, myp + mh, 0xFFE6E9EE);
            }
            if (!Cfg.mini) g.fill(ax, ay, ax + aw, ay + ah, 0xB0000000);
            Fx.t(g, Cfg.SHAPES[Cfg.shape], x + 6, y + 92, 0xFFFFFFFF);
            Fx.t(g, Cfg.CORNERS[Cfg.corner], x + 6, y + 104, 0xFF9FB0C8);
        } else if (tab == 1) {
            for (int i = 0; i < 5; i++) {
                int sx = ax + (i % 3) * 36, sy = ay + (i / 3) * 34;
                int land = Fx.themed(i, 0xFF5C8A3C, 0, false), wat = Fx.themed(i, 0xFE3F76E4, 0, false);
                g.fill(sx, sy, sx + 32, sy + 15, land);
                g.fill(sx, sy + 15, sx + 32, sy + 30, wat);
                Fx.frame(g, sx - 1, sy - 1, 34, 32, i == Cfg.type ? 0xFFFFFFFF : 0xFF000000);
            }
            Fx.t(g, Cfg.TYPES[Cfg.type], x + 6, y + 92, 0xFFFFFFFF);
        } else if (tab == 2) {
            g.fill(ax, ay, ax + aw, ay + ah, 0xFF2A3A55);
            int s = Math.max(1, Math.min(6, Math.round(Cfg.iconSize / 60f)));
            int ix = ax + aw / 2 - 4 * s, iy = ay + ah / 2 - 4 * s;
            if (Cfg.iconThrough) {
                g.fill(ax + 10, ay + 8, ax + aw - 10, ay + ah - 8, 0xFF6B6F76);
                Fx.ICONS[0].draw(g, ix, iy, s, 0xFFFF5050);
            } else {
                Fx.ICONS[0].draw(g, ix, iy, s, 0xFFFF5050);
                g.fill(ax + 10, ay + 8, ax + aw - 10, ay + ah - 8, 0xE06B6F76);
            }
            Fx.t(g, "Размер: " + Cfg.iconSize + "%", x + 6, y + 92, 0xFFFFFFFF);
            Fx.t(g, Cfg.iconThrough ? "видна сквозь блоки" : "за блоками скрыта", x + 6, y + 104, 0xFF9FB0C8);
        } else {
            g.fill(ax, ay, ax + aw, ay + ah, 0xFF3D5C2E);
            int sz = Cfg.MOBSIZE[Cfg.mobSize];
            if (Cfg.mobs && Cfg.MOBMAX[Cfg.mobMax] > 0) {
                UI.head(g, "zombie", ax + 22, ay + 22, true, sz);
                UI.head(g, "pig", ax + 52, ay + 38, false, sz);
                UI.head(g, "cow", ax + 82, ay + 22, false, sz);
            }
            Fx.t(g, "Макс.: " + (Cfg.MOBMAX[Cfg.mobMax] == 0 ? "выкл" : "" + Cfg.MOBMAX[Cfg.mobMax]), x + 6, y + 92, 0xFFFFFFFF);
            Fx.t(g, "Голова: " + sz + " px", x + 6, y + 104, 0xFF9FB0C8);
        }
    }

    // ---------- ввод ----------
    static void setSlider(Item it, int mx) {
        int tw = it.cw - 44;
        double t = Math.max(0, Math.min(1, (mx - it.cx) / (double) tw));
        it.set.accept(it.min + (int) Math.round(t * (it.max - it.min)));
        Cfg.save();
    }

    /** true — клик обработан внутри окна; false — клик снаружи (окно можно закрыть). */
    public static boolean click(double mx, double my, int b, int sw, int sh) {
        layout(sw, sh);
        if (mx < px || mx >= px + pw || my < py || my >= py + ph) return false;
        for (int i = 0; i < TABS.length; i++) {
            int ty = py + 32 + i * 28;
            if (mx >= px + 8 && mx < px + 92 && my >= ty && my < ty + 24) tab = i;
        }
        for (Item it : ITEMS.get(tab)) {
            if (mx < it.cx - 4 || mx >= it.cx + it.cw + 4 || my < it.cy || my >= it.cy + 18) continue;
            int v = it.get.getAsInt();
            if (it.type == 0) {
                it.set.accept(v == 0 ? 1 : 0);
            } else if (it.type == 1) {
                int n = it.max - it.min + 1;
                int d = (mx < it.cx + it.cw / 2.0) ? -1 : 1;
                if (b == 1) d = -d;
                it.set.accept(it.min + ((v - it.min + d + n) % n));
            } else {
                dragItem = it;
                setSlider(it, (int) mx);
            }
            Cfg.save();
        }
        return true;
    }

    public static void drag(double mx, double my) {
        if (dragItem != null) setSlider(dragItem, (int) mx);
    }

    public static void release() {
        dragItem = null;
    }
}

package jm;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Менеджер меток: вкладки «Метки смерти» и «Метки», выбор и удаление с подтверждением. */
public final class MarkerManager {
    private MarkerManager() {}

    static int tab, scroll, confirm, action;
    static Data.Marker sel;
    static int px, py, pw, ph;

    static boolean isDeath(Data.Marker m) {
        return m.name.startsWith("Смерть");
    }

    static List<Data.Marker> list() {
        List<Data.Marker> r = new ArrayList<>();
        for (Data.Marker m : Data.markers) if (isDeath(m) == (tab == 0)) r.add(m);
        return r;
    }

    static int count(boolean death) {
        int n = 0;
        for (Data.Marker m : Data.markers) if (isDeath(m) == death) n++;
        return n;
    }

    public static void open() {
        tab = 0;
        scroll = 0;
        confirm = 0;
        sel = null;
    }

    static void layout(int sw, int sh) {
        pw = Math.min(sw - 16, 380);
        ph = Math.min(sh - 16, 290);
        px = (sw - pw) / 2;
        py = (sh - ph) / 2;
    }

    static int listY() {
        return py + 56;
    }

    static int listH() {
        return ph - 56 - 44;
    }

    static int bw() {
        return (pw - 24) / 2;
    }

    static int by() {
        return py + ph - 34;
    }

    public static void draw(GuiGraphicsExtractor g, int mx, int my, int sw, int sh) {
        if (SettingsMenu.T.isEmpty()) SettingsMenu.loadTheme();
        layout(sw, sh);
        g.fill(0, 0, sw, sh, SettingsMenu.c("dim"));
        g.fill(px, py, px + pw, py + ph, SettingsMenu.c("panel_bg"));
        Fx.frame(g, px, py, pw, ph, SettingsMenu.c("panel_frame"));
        g.fill(px, py, px + pw, py + 22, SettingsMenu.c("header_bg"));
        g.fill(px, py + 22, px + pw, py + 24, SettingsMenu.c("accent"));
        Fx.ts(g, "Менеджер меток", px + 10, py + 7, SettingsMenu.c("title"));
        // вкладки
        String[] names = {"Метки смерти (" + count(true) + ")", "Метки (" + count(false) + ")"};
        int tw = (pw - 24) / 2;
        for (int i = 0; i < 2; i++) {
            int tx = px + 8 + i * (tw + 8);
            boolean hov = mx >= tx && mx < tx + tw && my >= py + 30 && my < py + 52;
            g.fill(tx, py + 30, tx + tw, py + 52, i == tab ? SettingsMenu.c("tab_selected") : hov ? SettingsMenu.c("tab_hover") : SettingsMenu.c("tab_bg"));
            Fx.t(g, names[i], tx + (tw - Fx.w(names[i])) / 2, py + 37, i == tab ? SettingsMenu.c("tab_text_sel") : SettingsMenu.c("tab_text"));
        }
        // список
        List<Data.Marker> l = list();
        int rows = Math.max(1, listH() / 24);
        scroll = Math.max(0, Math.min(Math.max(0, l.size() - rows), scroll));
        int ly = listY();
        g.fill(px + 8, ly, px + pw - 8, ly + listH(), SettingsMenu.c("preview_bg"));
        if (l.isEmpty()) Fx.t(g, tab == 0 ? "Меток смерти пока нет" : "Меток пока нет", px + 16, ly + 8, SettingsMenu.c("tip"));
        for (int i = 0; i < rows; i++) {
            int idx = scroll + i;
            if (idx >= l.size()) break;
            Data.Marker m = l.get(idx);
            int ry = ly + i * 24;
            boolean hov = mx >= px + 8 && mx < px + pw - 8 && my >= ry && my < ry + 24 && confirm == 0;
            boolean on = m == sel;
            g.fill(px + 9, ry + 1, px + pw - 9, ry + 23, on ? SettingsMenu.c("tab_selected") : hov ? SettingsMenu.c("row_hover") : SettingsMenu.c("row_bg"));
            if (m.pic != null) Fx.drawPic(g, m.pic, px + 14, ry + 4, 1);
            else Fx.ICONS[m.icon % Fx.ICONS.length].draw(g, px + 18, ry + 8, 1, 0xFF000000 | m.color);
            String dim = m.dim.contains(":") ? m.dim.substring(m.dim.indexOf(':') + 1) : m.dim;
            String xyz = m.x + " " + m.y + " " + m.z + "  " + dim;
            int maxW = pw - 16 - 40 - Fx.w(xyz) - 12;
            String name = m.name.isEmpty() ? "(без названия)" : m.name;
            while (name.length() > 1 && Fx.w(name) > maxW) name = name.substring(0, name.length() - 1);
            Fx.t(g, name, px + 36, ry + 8, SettingsMenu.c("text"));
            Fx.t(g, xyz, px + pw - 14 - Fx.w(xyz), ry + 8, SettingsMenu.c("tip"));
        }
        // кнопки
        boolean canSel = sel != null && l.contains(sel);
        button(g, px + 8, by(), bw(), 22, "Удалить выбранное", canSel, mx, my);
        button(g, px + 16 + bw(), by(), bw(), 22, "Удалить всё", !l.isEmpty(), mx, my);
        Fx.t(g, "Клик по метке — выбрать. Esc — закрыть.", px + 10, py + ph - 8 - 0, SettingsMenu.c("tip_dim"));
        if (confirm > 0) drawConfirm(g, mx, my, sw, sh);
    }

    static void button(GuiGraphicsExtractor g, int x, int y, int w, int h, String s, boolean on, int mx, int my) {
        boolean hov = on && mx >= x && mx < x + w && my >= y && my < y + h;
        g.fill(x, y, x + w, y + h, !on ? 0xFF2A2D33 : hov ? 0xFFB04040 : 0xFF8A3030);
        Fx.frame(g, x, y, w, h, SettingsMenu.c("panel_frame"));
        Fx.t(g, s, x + (w - Fx.w(s)) / 2, y + (h - 8) / 2, on ? 0xFFFFFFFF : 0xFF777C85);
    }

    static String[] confirmText() {
        if (action == 1) return new String[] {"Удалить выбранную метку?", "Вы уверены?"};
        if (tab == 0) return new String[] {"Удалить ВСЕ метки смерти?", "Вы уверены?"};
        if (confirm == 1) return new String[] {"Удалить ВСЕ метки?", "Вы уверены?"};
        return new String[] {"Точно удалить все метки?", "Это нельзя отменить."};
    }

    static void drawConfirm(GuiGraphicsExtractor g, int mx, int my, int sw, int sh) {
        int bx = sw / 2 - 130, byy = sh / 2 - 45;
        g.fill(0, 0, sw, sh, 0x70000000);
        g.fill(bx, byy, bx + 260, byy + 90, SettingsMenu.c("panel_bg"));
        Fx.frame(g, bx, byy, 260, 90, SettingsMenu.c("accent"));
        String[] t = confirmText();
        Fx.t(g, t[0], sw / 2 - Fx.w(t[0]) / 2, byy + 14, 0xFFFFFFFF);
        Fx.t(g, t[1], sw / 2 - Fx.w(t[1]) / 2, byy + 28, SettingsMenu.c("tip"));
        boolean hy = mx >= sw / 2 - 70 && mx < sw / 2 - 10 && my >= byy + 56 && my < byy + 76;
        boolean hn = mx >= sw / 2 + 10 && mx < sw / 2 + 70 && my >= byy + 56 && my < byy + 76;
        g.fill(sw / 2 - 70, byy + 56, sw / 2 - 10, byy + 76, hy ? 0xFFB04040 : 0xFF8A3030);
        g.fill(sw / 2 + 10, byy + 56, sw / 2 + 70, byy + 76, hn ? 0xFF4B5563 : 0xFF3A414C);
        Fx.frame(g, sw / 2 - 70, byy + 56, 60, 20, SettingsMenu.c("panel_frame"));
        Fx.frame(g, sw / 2 + 10, byy + 56, 60, 20, SettingsMenu.c("panel_frame"));
        Fx.t(g, "Да", sw / 2 - 40 - Fx.w("Да") / 2, byy + 62, 0xFFFFFFFF);
        Fx.t(g, "Нет", sw / 2 + 40 - Fx.w("Нет") / 2, byy + 62, 0xFFFFFFFF);
    }

    static void doDelete() {
        if (action == 1) {
            if (sel != null) Data.markers.remove(sel);
        } else {
            Data.markers.removeIf(m -> isDeath(m) == (tab == 0));
        }
        sel = null;
        Data.saveMeta();
    }

    /** true — клик обработан; false — клик снаружи окна (окно можно закрыть). */
    public static boolean click(double mx, double my, int b, int sw, int sh) {
        layout(sw, sh);
        if (confirm > 0) {
            int bx = sw / 2 - 130, byy = sh / 2 - 45;
            if (my >= byy + 56 && my < byy + 76) {
                if (mx >= sw / 2 - 70 && mx < sw / 2 - 10) {
                    if (action == 2 && tab == 1 && confirm == 1) {
                        confirm = 2; // второй вопрос: «Точно?»
                    } else {
                        doDelete();
                        confirm = 0;
                    }
                } else if (mx >= sw / 2 + 10 && mx < sw / 2 + 70) {
                    confirm = 0;
                }
            }
            return true;
        }
        if (mx < px || mx >= px + pw || my < py || my >= py + ph) return false;
        int tw = (pw - 24) / 2;
        for (int i = 0; i < 2; i++) {
            int tx = px + 8 + i * (tw + 8);
            if (mx >= tx && mx < tx + tw && my >= py + 30 && my < py + 52 && tab != i) {
                tab = i;
                scroll = 0;
                sel = null;
            }
        }
        List<Data.Marker> l = list();
        int rows = Math.max(1, listH() / 24);
        for (int i = 0; i < rows; i++) {
            int idx = scroll + i;
            if (idx >= l.size()) break;
            int ry = listY() + i * 24;
            if (mx >= px + 8 && mx < px + pw - 8 && my >= ry && my < ry + 24) sel = l.get(idx);
        }
        if (my >= by() && my < by() + 22) {
            if (mx >= px + 8 && mx < px + 8 + bw() && sel != null && l.contains(sel)) {
                action = 1;
                confirm = 1;
            } else if (mx >= px + 16 + bw() && mx < px + 16 + 2 * bw() && !l.isEmpty()) {
                action = 2;
                confirm = 1;
            }
        }
        return true;
    }

    public static void scroll(double sy) {
        scroll += sy < 0 ? 1 : -1;
    }

    /** Esc: сначала закрывает вопрос подтверждения. */
    public static boolean escape() {
        if (confirm > 0) {
            confirm = 0;
            return true;
        }
        return false;
    }
}

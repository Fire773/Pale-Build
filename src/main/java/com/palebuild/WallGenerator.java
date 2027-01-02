package com.palebuild;

import com.palebuild.HouseGenerator.Pos;
import java.util.*;

/** Saf Java sur ve kapı kulesi üretici. */
public final class WallGenerator {
    private record Style(String[] body, String[] base, String pillar, String trim, String deck) {}
    private static String[] s(String v) { return v.split(" "); }
    private static final Map<String,Style> STYLES = new LinkedHashMap<>();
    static {
        STYLES.put("tas", new Style(s("stone_bricks stone_bricks stone_bricks cracked_stone_bricks andesite"),
                s("cobblestone mossy_cobblestone cobblestone stone"), "stripped_spruce_log[axis=y]", "spruce", "spruce_planks"));
        STYLES.put("koyu", new Style(s("deepslate_bricks deepslate_bricks cracked_deepslate_bricks deepslate_tiles"),
                s("cobbled_deepslate deepslate_bricks"), "polished_basalt[axis=y]", "deepslate_brick", "deepslate_tiles"));
        STYLES.put("kum", new Style(s("sandstone sandstone smooth_sandstone cut_sandstone"),
                s("sandstone smooth_sandstone"), "stripped_oak_log[axis=y]", "sandstone", "smooth_sandstone"));
        STYLES.put("yosunlu", new Style(s("stone_bricks stone_bricks mossy_stone_bricks cracked_stone_bricks"),
                s("mossy_cobblestone cobblestone mossy_stone_bricks"), "stone_bricks", "stone_brick", "stone_bricks"));
    }
    public static List<String> styles() { return new ArrayList<>(STYLES.keySet()); }

    private static final String AIR = "air";
    private final Map<Pos,String> m = new LinkedHashMap<>();
    private final Random r;
    private final Style st;

    private WallGenerator(String style, long seed) { st = STYLES.get(style); r = new Random(seed); r.nextLong(); }

    private String body() { return st.body[r.nextInt(st.body.length)]; }
    private String base() { return st.base[r.nextInt(st.base.length)]; }
    private static String cardinal(double dx, double dz) {
        return Math.abs(dx) > Math.abs(dz) ? (dx > 0 ? "east" : "west") : (dz > 0 ? "south" : "north");
    }
    private String stair(String facing, boolean top) { return st.trim+"_stairs[facing="+facing+",half="+(top?"top":"bottom")+"]"; }
    private void set(int x, int y, int z, String b) { m.put(new Pos(x,y,z), b); }

    /**
     * points: {x, zemin y, z}. viewerX/Z: süslü (dış) yüz bu noktaya bakar.
     * Son nokta ilk noktaya yakınsa sur kapanır.
     */
    public static Map<Pos,String> wall(List<int[]> points, boolean big, String style, double viewerX, double viewerZ, long seed) {
        WallGenerator g = new WallGenerator(style, seed);
        List<int[]> pts = new ArrayList<>(points);
        int[] a = pts.get(0), z = pts.get(pts.size()-1);
        boolean closed = pts.size() > 3 && Math.hypot(a[0]-z[0], a[2]-z[2]) <= 4;
        if (closed) pts.set(pts.size()-1, a);
        g.build(PathGenerator.sample(pts), pts, big, closed, viewerX, viewerZ);
        return g.m;
    }

    private void build(List<double[]> line, List<int[]> pts, boolean big, boolean closed, double vx, double vz) {
        int h = big ? 10 : 5;
        double half = big ? 2.0 : 0.75;
        int spacing = big ? 7 : 5;

        // dış yüz: izleyiciye en yakın örnekte izleyicinin olduğu taraf
        double[] near = line.get(0);
        for (double[] q : line) if (Math.hypot(q[0]-vx, q[2]-vz) < Math.hypot(near[0]-vx, near[2]-vz)) near = q;
        double outer = (-near[4])*(vx-near[0]) + near[3]*(vz-near[2]) >= 0 ? 1 : -1;

        // her sütun: {uzaklık, y, x, z, eğri boyunca mesafe, yanal konum, iç yön x, iç yön z}
        Map<Long,double[]> cells = new LinkedHashMap<>();
        double walked = 0;
        int reach = (int)Math.ceil(half)+2;
        for (int i=0; i<line.size(); i++) {
            double[] q = line.get(i);
            if (i > 0) walked += Math.hypot(q[0]-line.get(i-1)[0], q[2]-line.get(i-1)[2]);
            double nx = -q[4]*outer, nz = q[3]*outer;
            for (int ox=-reach; ox<=reach; ox++) for (int oz=-reach; oz<=reach; oz++) {
                int x = (int)Math.round(q[0])+ox, z = (int)Math.round(q[2])+oz;
                double dist = Math.hypot(x-q[0], z-q[2]);
                long key = ((long)x<<32) ^ (z & 0xffffffffL);
                double[] old = cells.get(key);
                if (old == null || dist < old[0]) {
                    double lateral = (x-q[0])*nx + (z-q[2])*nz;
                    cells.put(key, new double[]{dist, q[1], x, z, walked, lateral, -nx, -nz});
                }
            }
        }

        for (double[] c : cells.values()) {
            double dist = c[0], s = c[4], lat = c[5];
            int y = (int)Math.round(c[1]), x = (int)c[2], z = (int)c[3];
            String in = cardinal(c[6], c[7]), out = cardinal(-c[6], -c[7]);
            double phase = s % spacing;
            if (dist <= half+0.25) {
                boolean face = lat > half-0.75, backFace = lat < -half+0.75;
                boolean slit = face && Math.abs(phase - spacing/2.0 - 0.5) < 0.6;
                for (int dy=1; dy<=h; dy++) {
                    String b = dy <= 2 ? base() : body();
                    if (big && dy == 6 && face) b = st.trim+"_slab[type=double]";
                    if (slit && (dy == 3 || dy == 4 || (big && (dy == 7 || dy == 8)))) b = AIR;
                    set(x, y+dy, z, b);
                }
                if (big) {
                    set(x, y+h, z, st.deck);
                    if (backFace) set(x, y+h+1, z, st.trim+"_slab[type=bottom]");
                }
            } else if (dist <= half+1.35 && lat > 0) {
                // dış taraf: payanda, taşan konsol ve mazgallar
                boolean pillar = phase < 1.3;
                if (pillar) {
                    for (int dy=1; dy<h; dy++) set(x, y+dy, z, st.pillar);
                } else {
                    set(x, y+1, z, stair(in, false));
                    if (phase >= 1.3 && phase < 2.4) set(x, y+h-1, z, "lantern[hanging=true]");
                }
                set(x, y+h, z, stair(in, true));
                set(x, y+h+1, z, body());
                if (((int)s) % 3 != 2) set(x, y+h+2, z, body());
                else set(x, y+h+2, z, st.trim+"_slab[type=bottom]");
            }
        }

        // kuleler: açık surun iki ucu; büyük surda ayrıca ~40 blokta bir (tıklama sayısından bağımsız)
        List<int[]> towers = new ArrayList<>();
        towers.add(pts.get(0));
        if (!closed) towers.add(pts.get(pts.size()-1));
        if (big) {
            int parts = (int)Math.round(walked / 40.0);
            double run = 0; int next = 1;
            for (int i=1; i<line.size() && next < parts; i++) {
                double[] q = line.get(i);
                run += Math.hypot(q[0]-line.get(i-1)[0], q[2]-line.get(i-1)[2]);
                if (run >= walked * next / parts) {
                    towers.add(new int[]{(int)Math.round(q[0]), (int)Math.round(q[1]), (int)Math.round(q[2])});
                    next++;
                }
            }
        }
        for (int[] p : towers) tower(p[0], p[1], p[2], big ? 5 : 3, h + (big ? 4 : 3));
    }

    private void tower(int cx, int y, int cz, int rad, int h) {
        for (int x=-rad-1; x<=rad+1; x++) for (int z=-rad-1; z<=rad+1; z++) {
            double d = Math.hypot(x, z);
            int px = cx+x, pz = cz+z;
            String in = cardinal(-x, -z);
            if (d <= rad+0.4) {
                boolean shell = d > rad-1.1;
                boolean slit = shell && (x == 0 || z == 0);
                for (int dy=1; dy<=h; dy++) {
                    String b = shell ? (dy <= 2 ? base() : body()) : AIR;
                    if (slit && dy % 5 >= 3 && dy < h-1) b = AIR;
                    if (dy == h) b = st.deck;
                    set(px, y+dy, pz, b);
                }
                for (int dy=h+1; dy<=h+3; dy++) set(px, y+dy, pz, AIR);
            } else if (d <= rad+1.4) {
                boolean rib = x == 0 || z == 0 || Math.abs(x) == Math.abs(z);
                if (rib) for (int dy=1; dy<h; dy++) set(px, y+dy, pz, st.pillar);
                else set(px, y+1, pz, stair(in, false));
                set(px, y+h, pz, stair(in, true));
                set(px, y+h+1, pz, body());
                int sector = (int)Math.floor((Math.atan2(z, x)+Math.PI) * (rad+1) / 1.6);
                if (sector % 2 == 0) set(px, y+h+2, pz, body());
            }
        }
    }

    /** Kapı kulesi. Yerel koordinat: x genişlik (0 merkez), z=0 ön yüz (izleyiciye bakar), y=1 zemin üstü. */
    public static Map<Pos,String> gate(boolean big, String style, long seed) {
        WallGenerator g = new WallGenerator(style, seed);
        int open = big ? 2 : 1;               // geçidin yarı genişliği
        int openH = big ? 7 : 4;
        int tower = big ? 5 : 3;              // yan kule genişliği
        int depth = big ? 7 : 4;
        int h = big ? 14 : 8;
        int outerX = open + tower;
        for (int x=-outerX; x<=outerX; x++) for (int z=0; z<depth; z++) {
            boolean side = Math.abs(x) > open;
            int top = side ? h : h-2;
            int ax = Math.abs(x) - open;      // 1 = geçide bitişik
            boolean corner = side && (ax == 1 || ax == tower) && (z == 0 || z == depth-1);
            for (int y=1; y<=top; y++) {
                String b = corner ? g.st.pillar : y <= 2 ? g.base() : g.body();
                if (!side && y <= openH) b = AIR;
                if (side && z == 0 && ax == (tower+1)/2 && y % 5 >= 3 && y < h-1) b = AIR;
                g.set(x, y, z, b);
            }
            if (!side) g.set(x, 0, z, g.base());
        }
        // kemer
        for (int z=0; z<depth; z++) {
            g.set(-open, openH, z, g.stair("west", true));
            g.set(open, openH, z, g.stair("east", true));
            if (big) g.set(-open, openH-1, z, g.st.trim+"_slab[type=top]");
            if (big) g.set(open, openH-1, z, g.st.trim+"_slab[type=top]");
        }
        // yukarı çekilmiş demir parmaklık
        for (int x=-open; x<=open; x++)
            for (int y=openH-1; y<openH; y++)
                if (Math.abs(x) < open || !big) g.set(x, y, 1, "iron_bars[east=true,west=true]");
        // taşan mazgallar
        for (int x=-outerX-1; x<=outerX+1; x++) for (int z=-1; z<=depth; z++) {
            boolean side = Math.abs(x) > open;
            int top = side ? h : h-2;
            boolean rim = z == -1 || z == depth || Math.abs(x) == outerX+1;
            if (!rim) { if (x != 0 || z != 0) g.set(x, top, z, g.st.deck); continue; }
            String facing = z == -1 ? "south" : z == depth ? "north" : x < 0 ? "east" : "west";
            g.set(x, top, z, g.stair(facing, true));
            g.set(x, top+1, z, g.body());
            if (Math.floorMod(x+z, 2) == 0) g.set(x, top+2, z, g.body());
        }
        for (int x : new int[]{-open-1, open+1}) g.set(x, openH-1, -1, "lantern[hanging=false]");
        for (int x : new int[]{-open-1, open+1}) g.set(x, openH-2, -1, g.stair("south", true));
        return g.m;
    }
}

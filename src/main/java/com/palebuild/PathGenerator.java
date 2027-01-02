package com.palebuild;

import java.util.*;

/** Saf Java yol üretici: noktalardan geçen yumuşak eğri + tema süsleri. */
public final class PathGenerator {
    /** Bir sütun: ground zeminin yeni bloğu, above zeminin 1 üstünden başlayan bloklar (null = boş). */
    public record Column(int x, int z, int y, String ground, String[] above) {}
    private record Theme(String[] surface, String[] edge, String[] verge, String[] plants, String[] solids,
                         String post, String base, String beam, String arm, String lamp) {}

    private static String[] s(String v) { return v.split(" "); }
    private static final Map<String,Theme> THEMES = new LinkedHashMap<>();
    static {
        THEMES.put("doga", new Theme(s("dirt_path dirt_path dirt_path coarse_dirt rooted_dirt"), s("coarse_dirt rooted_dirt dirt_path"),
                s("grass_block"), s("short_grass short_grass short_grass fern azure_bluet dandelion"),
                s("oak_leaves[persistent=true] oak_leaves[persistent=true] azalea_leaves[persistent=true] mossy_cobblestone_slab mossy_cobblestone oak_fence"),
                "oak_fence", "cobblestone_wall", "oak_planks", "oak_slab[type=top]", "lantern[hanging=true]"));
        THEMES.put("tas", new Theme(s("cobblestone cobblestone andesite stone gravel"), s("mossy_cobblestone andesite cobblestone"),
                s("grass_block grass_block podzol"), s("short_grass fern"),
                s("andesite_slab cobblestone_slab stone andesite andesite_stairs"),
                "spruce_fence", "cobblestone_wall", "spruce_planks", "spruce_slab[type=top]", "lantern[hanging=true]"));
        THEMES.put("cicekli", new Theme(s("dirt_path"), s("dirt_path moss_block"),
                s("moss_block grass_block"), s("pink_petals pink_petals[flower_amount=3] oxeye_daisy allium azure_bluet short_grass"),
                s("flowering_azalea_leaves[persistent=true] azalea_leaves[persistent=true]"),
                "cherry_fence", "stone_brick_wall", "cherry_planks", "cherry_slab[type=top]", "lantern[hanging=true]"));
        THEMES.put("rustik", new Theme(s("packed_mud packed_mud dirt_path coarse_dirt"), s("coarse_dirt rooted_dirt"),
                s("grass_block coarse_dirt"), s("short_grass fern dead_bush"),
                s("hay_block[axis=y] hay_block[axis=x] oak_log[axis=x] composter barrel"),
                "spruce_fence", "cobblestone_wall", "spruce_planks", "spruce_slab[type=top]", "lantern[hanging=true]"));
        THEMES.put("nether", new Theme(s("soul_soil soul_soil soul_soil soul_sand"), s("blackstone polished_blackstone_bricks"),
                s("crimson_nylium warped_nylium blackstone"), s("nether"),
                s("blackstone_slab blackstone polished_blackstone_brick_wall"),
                "nether_brick_fence", "polished_blackstone_wall", "crimson_planks", "crimson_slab[type=top]", "soul_lantern[hanging=true]"));
    }
    public static List<String> themes() { return new ArrayList<>(THEMES.keySet()); }

    /** points: {x, y, z}. theme adı ya da virgülle blok listesi. */
    public static List<Column> generate(List<int[]> points, int width, String theme, long seed) {
        Random r = new Random(seed); r.nextLong();
        Theme t = THEMES.get(theme);
        String[] surface = t != null ? t.surface : theme.split(",");

        List<double[]> line = sample(points);

        // her sütunun eğriye en yakın uzaklığı
        Map<Long,double[]> cells = new LinkedHashMap<>();
        int reach = width/2 + 3;
        for (double[] q : line) {
            for (int ox=-reach; ox<=reach; ox++) for (int oz=-reach; oz<=reach; oz++) {
                int x = (int)Math.round(q[0])+ox, z = (int)Math.round(q[2])+oz;
                double dist = Math.hypot(x-q[0], z-q[2]);
                long key = ((long)x<<32) ^ (z & 0xffffffffL);
                double[] old = cells.get(key);
                if (old == null || dist < old[0]) cells.put(key, new double[]{dist, q[1], x, z});
            }
        }

        double half = width/2.0;
        Map<Long,Column> out = new LinkedHashMap<>();
        cells.forEach((key, c) -> {
            double dist = c[0]; int y = (int)Math.round(c[1]), x = (int)c[2], z = (int)c[3];
            double edge = half + (r.nextDouble()-0.5)*0.9;
            if (dist <= edge) {
                boolean rim = width >= 3 && dist > half-0.9;
                String[] from = t != null && rim && r.nextInt(100) < 55 ? t.edge : surface;
                String[] above = new String[2];
                if (t != null && rim && r.nextInt(100) < 3) above[0] = theme.equals("nether") ? "polished_blackstone_button[face=floor]" : "stone_button[face=floor]";
                out.put(key, new Column(x,z,y, from[r.nextInt(from.length)], above));
            } else if (t != null && dist <= half+1.8) {
                int roll = r.nextInt(100);
                if (roll >= 55) return; // kenar düzensiz kalsın
                String ground = t.verge[r.nextInt(t.verge.length)];
                String[] above = new String[2];
                if (roll < 17) above[0] = plant(t, ground, r);
                else if (roll < 24) above[0] = t.solids[r.nextInt(t.solids.length)];
                out.put(key, new Column(x,z,y, ground, above));
            }
        });

        if (t != null) lamps(out, line, half, t);
        return new ArrayList<>(out.values());
    }

    /** Noktalardan geçen Catmull-Rom eğrisi: {x, y, z, yön x, yön z} örnekleri. */
    static List<double[]> sample(List<int[]> points) {
        // Catmull-Rom eğrisini sık örnekle: {x, y, z, yön x, yön z}
        List<double[]> line = new ArrayList<>();
        for (int i=0; i+1<points.size(); i++) {
            int[] p0 = points.get(Math.max(0,i-1)), p1 = points.get(i), p2 = points.get(i+1),
                  p3 = points.get(Math.min(points.size()-1, i+2));
            int steps = (int)Math.ceil(Math.hypot(p2[0]-p1[0], p2[2]-p1[2])*3)+1;
            for (int k=0; k<=steps; k++) {
                double u = (double)k/steps;
                double x = spline(p0[0],p1[0],p2[0],p3[0],u), z = spline(p0[2],p1[2],p2[2],p3[2],u);
                double y = p1[1] + (p2[1]-p1[1])*u;
                double[] prev = line.isEmpty() ? new double[]{p1[0],p1[1],p1[2],1,0} : line.get(line.size()-1);
                double dx = x-prev[0], dz = z-prev[2], n = Math.hypot(dx,dz);
                line.add(n < 1e-6 ? new double[]{x,y,z,prev[3],prev[4]} : new double[]{x,y,z,dx/n,dz/n});
            }
        }

        return line;
    }

    private static String plant(Theme t, String ground, Random r) {
        if (!t.plants[0].equals("nether")) return t.plants[r.nextInt(t.plants.length)];
        if (ground.startsWith("crimson")) return r.nextBoolean() ? "crimson_roots" : "crimson_fungus";
        if (ground.startsWith("warped")) return r.nextBoolean() ? "warped_roots" : "warped_fungus";
        return null;
    }

    /** ~14 blokta bir, sağlı sollu sokak lambası. */
    private static void lamps(Map<Long,Column> out, List<double[]> line, double half, Theme t) {
        double walked = 7; int side = 1;
        for (int i=1; i<line.size(); i++) {
            double[] a = line.get(i-1), b = line.get(i);
            walked += Math.hypot(b[0]-a[0], b[2]-a[2]);
            if (walked < 14) continue;
            walked = 0; side = -side;
            // yola dik yön, eksene yuvarlanmış
            double nx = -b[4]*side, nz = b[3]*side;
            int ax = Math.abs(nx) >= Math.abs(nz) ? (int)Math.signum(nx) : 0, az = ax == 0 ? (int)Math.signum(nz) : 0;
            int off = (int)Math.ceil(half)+1;
            int x = (int)Math.round(b[0])+ax*off, z = (int)Math.round(b[2])+az*off, y = (int)Math.round(b[1]);
            put(out, x, z, y, t.verge[0], new String[]{t.base, t.post, t.post, t.beam});
            put(out, x-ax, z-az, y, null, new String[]{null, null, t.lamp, t.arm});
        }
    }

    private static void put(Map<Long,Column> out, int x, int z, int y, String ground, String[] above) {
        long key = ((long)x<<32) ^ (z & 0xffffffffL);
        Column old = out.get(key);
        out.put(key, new Column(x,z,y, ground != null || old == null ? ground : old.ground(), above));
    }

    private static double spline(double a, double b, double c, double d, double u) {
        return 0.5*(2*b + (c-a)*u + (2*a-5*b+4*c-d)*u*u + (3*b-a-3*c+d)*u*u*u);
    }
}

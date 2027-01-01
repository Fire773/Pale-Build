package com.palebuild;

import com.palebuild.HouseGenerator.Pos;
import java.util.*;

/** Saf Java ağaç üretici. (0,0,0) gövdenin en alt bloğudur. */
public final class TreeGenerator {
    public static final List<String> TYPES = List.of("mese", "ladin", "hus", "sakura", "karamese");

    private final Map<Pos,String> m = new LinkedHashMap<>();
    private final Random r;
    private final String log, leaves;

    private TreeGenerator(String wood, long seed) {
        r = new Random(seed); r.nextLong();
        log = wood+"_log"; leaves = wood+"_leaves[persistent=true]";
    }

    /** size: 0 küçük, 1 orta, 2 büyük */
    public static Map<Pos,String> generate(String type, int size, long seed) {
        String wood = switch (type) {
            case "mese" -> "oak"; case "ladin" -> "spruce"; case "hus" -> "birch";
            case "sakura" -> "cherry"; case "karamese" -> "dark_oak";
            default -> throw new IllegalArgumentException(type);
        };
        TreeGenerator g = new TreeGenerator(wood, seed);
        switch (type) {
            case "ladin" -> g.spruce(size);
            case "hus" -> g.birch(size);
            case "sakura" -> g.branching(new int[]{5,6,8}[size], size+3, new int[]{3,3,4}[size], 1.8, size==2, true);
            case "karamese" -> g.branching(new int[]{4,6,8}[size], size+3, new int[]{3,4,5}[size], 2.5, size>0, false);
            default -> g.branching(new int[]{4,6,9}[size], size+2, new int[]{2,3,4}[size], 2.2, size==2, false);
        }
        return g.m;
    }

    private void wood(int x, int y, int z, String axis) { m.put(new Pos(x,y,z), log+"[axis="+axis+"]"); }

    private void trunk(int height, boolean thick) {
        for (int y=0; y<height; y++) {
            wood(0,y,0,"y");
            if (thick) { wood(1,y,0,"y"); wood(0,y,1,"y"); wood(1,y,1,"y"); }
        }
    }

    private void blob(int cx, int cy, int cz, double rx, double ry) {
        int a = (int)Math.ceil(rx), b = (int)Math.ceil(ry);
        for (int x=-a; x<=a; x++) for (int y=-b; y<=b; y++) for (int z=-a; z<=a; z++) {
            double dist = (x*x+z*z)/(rx*rx) + (y*y)/(ry*ry);
            if (dist <= 1.0 + r.nextDouble()*0.35 - 0.2) m.putIfAbsent(new Pos(cx+x, cy+y, cz+z), leaves);
        }
    }

    private void branching(int height, int count, int radius, double flat, boolean thick, boolean drooping) {
        height += r.nextInt(2);
        trunk(height, thick);
        double start = r.nextDouble()*Math.PI*2;
        List<int[]> tips = new ArrayList<>();
        for (int i=0; i<count; i++) {
            double ang = start + i*Math.PI*2/count + r.nextDouble()*0.6;
            int len = Math.max(1, radius-1) + r.nextInt(2);
            int y = height - 2 - r.nextInt(2), x = 0, z = 0;
            for (int s=1; s<=len; s++) {
                x = (int)Math.round(Math.cos(ang)*s); z = (int)Math.round(Math.sin(ang)*s);
                if (s % 2 == 0) y++;
                wood(x, y, z, Math.abs(Math.cos(ang)) > Math.abs(Math.sin(ang)) ? "x" : "z");
            }
            tips.add(new int[]{x, y+1, z});
        }
        blob(0, height, 0, radius+0.5, Math.max(1.6, radius/flat*1.5));
        for (int[] t : tips) blob(t[0], t[1], t[2], radius*0.8+0.4, Math.max(1.4, radius/flat));
        if (drooping) { // sakura sarkıtları
            for (Pos p : new ArrayList<>(m.keySet())) {
                if (!m.get(p).equals(leaves) || p.y() < 3 || m.containsKey(new Pos(p.x(), p.y()-1, p.z()))) continue;
                if (r.nextInt(100) < 14)
                    for (int d=1; d<=1+r.nextInt(2); d++) m.putIfAbsent(new Pos(p.x(), p.y()-d, p.z()), leaves);
            }
        }
    }

    private void spruce(int size) {
        int height = new int[]{7,11,17}[size] + r.nextInt(3);
        boolean thick = size == 2;
        trunk(height, thick);
        int max = new int[]{2,3,5}[size];
        int base = size == 0 ? 2 : 3;
        for (int y=base; y<height; y++) {
            double t = (double)(height-y)/(height-base);
            double rad = Math.max(1, max*t) - ((height-y)%2==0 ? 1 : 0);
            disc(y, rad, thick);
        }
        disc(height, thick ? 0.8 : 0.5, thick);
        m.putIfAbsent(new Pos(0, height+1, 0), leaves);
    }

    private void disc(int y, double rad, boolean thick) {
        int a = (int)Math.ceil(rad)+1, o = thick ? 1 : 0;
        for (int x=-a; x<=a+o; x++) for (int z=-a; z<=a+o; z++) {
            double dx = x - o*0.5, dz = z - o*0.5;
            if (Math.sqrt(dx*dx+dz*dz) <= rad + o*0.7 + 0.25) m.putIfAbsent(new Pos(x,y,z), leaves);
        }
    }

    private void birch(int size) {
        int height = new int[]{5,7,10}[size] + r.nextInt(3);
        trunk(height, false);
        double rx = new double[]{1.7,2.3,3.0}[size];
        blob(0, height-1, 0, rx, rx+0.6);
        blob(r.nextInt(3)-1, height-3, r.nextInt(3)-1, rx*0.8, rx*0.7);
        m.putIfAbsent(new Pos(0, height+(int)rx, 0), leaves);
    }
}

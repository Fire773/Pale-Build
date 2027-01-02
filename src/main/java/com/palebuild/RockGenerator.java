package com.palebuild;

import com.palebuild.HouseGenerator.Pos;
import java.util.*;

/** Saf Java kayalık üretici. y=0 zemin bloğunun bir üstüdür; negatif y gömülü kısım. */
public final class RockGenerator {
    private static final Map<String,String[]> TYPES = new LinkedHashMap<>();
    static {
        TYPES.put("tas", "stone stone stone andesite andesite cobblestone tuff".split(" "));
        TYPES.put("yosunlu", "stone andesite cobblestone mossy_cobblestone mossy_cobblestone".split(" "));
        TYPES.put("derin", "deepslate deepslate cobbled_deepslate tuff blackstone".split(" "));
        TYPES.put("kum", "sandstone sandstone smooth_sandstone cut_sandstone sand".split(" "));
    }
    public static List<String> types() { return new ArrayList<>(TYPES.keySet()); }

    /** size: 0 küçük, 1 orta, 2 büyük */
    public static Map<Pos,String> generate(String type, int size, long seed) {
        String[] mix = TYPES.get(type);
        Random r = new Random(seed); r.nextLong();
        Map<Pos,String> m = new LinkedHashMap<>();
        int base = new int[]{2,3,5}[size];
        int lumps = new int[]{2,4,6}[size];
        for (int i=0; i<lumps; i++) {
            // ilk parça ana kütle, diğerleri çevresinde daha küçük
            double rad = i==0 ? base : base*(0.4+r.nextDouble()*0.35);
            double cx = i==0 ? 0 : (r.nextDouble()-0.5)*base*2.2, cz = i==0 ? 0 : (r.nextDouble()-0.5)*base*2.2;
            double rx = rad*(0.8+r.nextDouble()*0.5), ry = rad*(0.7+r.nextDouble()*(i==0?0.8:0.4)), rz = rad*(0.8+r.nextDouble()*0.5);
            for (int x=(int)Math.floor(cx-rx-1); x<=cx+rx+1; x++)
                for (int y=-2; y<=ry+1; y++)
                    for (int z=(int)Math.floor(cz-rz-1); z<=cz+rz+1; z++) {
                        double d = sq((x-cx)/rx) + sq(y/ry) + sq((z-cz)/rz);
                        if (d <= 1.0 + r.nextDouble()*0.3 - 0.15) m.put(new Pos(x,y,z), mix[r.nextInt(mix.length)]);
                    }
        }
        if (type.equals("yosunlu") || type.equals("tas")) {
            int chance = type.equals("yosunlu") ? 60 : 12;
            for (Pos p : new ArrayList<>(m.keySet()))
                if (!m.containsKey(new Pos(p.x(), p.y()+1, p.z())) && r.nextInt(100) < chance) m.put(p, "moss_block");
        }
        return m;
    }
    private static double sq(double v) { return v*v; }
}

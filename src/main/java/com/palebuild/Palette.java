package com.palebuild;

import java.util.*;

/** Bir palet: her rol için 1-3 blok (birden fazlaysa karışık kullanılır). */
public final class Palette {
    public enum Role {
        DUVAR("duvar"), DESEN("desen"), DIREK("direk"), KIRIS("kiris"),
        TEMEL("temel"), ZEMIN("zemin"), CATI("cati"), KENAR("kenar"),
        CAM("cam"), KAPI("kapi"), BACA("baca"), BITKI("bitki");
        public final String id;
        Role(String id) { this.id = id; }
        public static Role of(String s) {
            for (Role r : values()) if (r.id.equals(s)) return r;
            return null;
        }
    }
    public static final int MAX = 3;
    private final EnumMap<Role,List<String>> map = new EnumMap<>(Role.class);

    public List<String> get(Role r) { return map.getOrDefault(r, MESE.map.get(r)); }
    public List<String> raw(Role r) { return map.getOrDefault(r, List.of()); }
    public void set(Role r, List<String> blocks) {
        if (blocks.isEmpty()) map.remove(r);
        else map.put(r, List.copyOf(blocks.subList(0, Math.min(MAX, blocks.size()))));
    }

    /** "oak_planks" -> "oak", "stone_bricks" -> "stone_brick" (merdiven/yarım blok ailesi). */
    public static String family(String n) {
        if (n.endsWith("_stairs")) return n.substring(0, n.length()-7);
        if (n.endsWith("_slab")) return n.substring(0, n.length()-5);
        if (n.endsWith("_planks")) return n.substring(0, n.length()-7);
        if (n.endsWith("bricks") || n.endsWith("tiles")) return n.substring(0, n.length()-1);
        if (n.equals("quartz_block")) return "quartz";
        if (n.equals("purpur_block")) return "purpur";
        return n;
    }

    public static final Palette MESE = new Palette();
    public static final Map<String,Palette> BUILTIN = new LinkedHashMap<>();
    private static Palette make(String wall, String accent, String post, String beam, String floor,
                                String roof, String trim, String door, String leaves) {
        Palette p = new Palette();
        String[] v = {wall, accent, post, beam, "cobblestone,mossy_cobblestone,stone_bricks", floor,
                roof, trim, "glass_pane", door, "bricks", leaves};
        for (Role r : Role.values()) p.set(r, List.of(v[r.ordinal()].split(",")));
        return p;
    }
    static {
        Palette mese = make("oak_planks","stripped_oak_log","stripped_spruce_log","stripped_spruce_log",
                "spruce_planks","oak_planks","spruce_planks","oak_door","oak_leaves");
        MESE.map.putAll(mese.map);
        BUILTIN.put("mese", MESE);
        BUILTIN.put("ladin", make("spruce_planks","stripped_spruce_log","stripped_dark_oak_log","dark_oak_log",
                "oak_planks","spruce_planks","dark_oak_planks","spruce_door","spruce_leaves"));
        BUILTIN.put("karamese", make("birch_planks","stripped_birch_log","dark_oak_log","stripped_dark_oak_log",
                "spruce_planks","dark_oak_planks","deepslate_tiles","dark_oak_door","azalea_leaves"));
    }
}

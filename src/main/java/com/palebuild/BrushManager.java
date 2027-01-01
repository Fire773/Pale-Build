package com.palebuild;

import net.kyori.adventure.text.Component;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

/** Fırça eşyası: sağ tık uygular, sol tık geri alır. Ayar eşyanın üzerinde saklanır. */
final class BrushManager implements Listener {
    private static final Map<String,String> PATHS = new LinkedHashMap<>();
    static {
        PATHS.put("toprak", "dirt_path,dirt_path,dirt_path,coarse_dirt,rooted_dirt");
        PATHS.put("tas", "cobblestone,stone,andesite,gravel,mossy_cobblestone");
        PATHS.put("karisik", "dirt_path,dirt_path,gravel,coarse_dirt,cobblestone");
        PATHS.put("tugla", "stone_bricks,stone_bricks,cracked_stone_bricks,mossy_stone_bricks");
    }
    private static final List<String> SIZES = List.of("küçük", "orta", "büyük");

    private final PaleBuildPlugin plugin;
    private final PaletteManager palettes;
    private final NamespacedKey key;
    private final Map<UUID,Block> pathStart = new HashMap<>();
    private final Map<UUID,Long> lastClick = new HashMap<>();

    BrushManager(PaleBuildPlugin plugin, PaletteManager palettes) {
        this.plugin = plugin; this.palettes = palettes;
        this.key = new NamespacedKey(plugin, "brush");
    }

    private static int size(String s) {
        return switch (PaleBuildPlugin.norm(s)) { case "kucuk" -> 0; case "orta" -> 1; case "buyuk" -> 2; default -> -1; };
    }

    private static List<String> pathBlocks(String spec) {
        List<String> out = new ArrayList<>();
        for (String s : PATHS.getOrDefault(spec, spec).split(",")) {
            Material mat = Material.matchMaterial(s);
            if (mat == null || !mat.isBlock() || !mat.isSolid()) return null;
            out.add(mat.getKey().getKey());
        }
        return out.isEmpty() ? null : out;
    }

    void command(Player p, String[] args) {
        String type = args.length > 1 ? PaleBuildPlugin.norm(args[1]) : "";
        String spec = null;
        try {
            switch (type) {
                case "yol" -> {
                    String pal = args.length > 2 ? args[2].toLowerCase(Locale.ROOT) : "toprak";
                    int width = args.length > 3 ? Integer.parseInt(args[3]) : 3;
                    if (pathBlocks(pal) != null && width >= 1 && width <= 9) spec = "yol " + pal + " " + width;
                }
                case "agac", "orman" -> {
                    String tree = args.length > 2 ? PaleBuildPlugin.norm(args[2]) : "rastgele";
                    if (!tree.equals("rastgele") && !TreeGenerator.TYPES.contains(tree)) break;
                    if (type.equals("agac")) {
                        int s = args.length > 3 ? size(args[3]) : 1;
                        if (s >= 0) spec = "agac " + tree + " " + s;
                    } else {
                        int radius = args.length > 3 ? Integer.parseInt(args[3]) : 10;
                        if (radius >= 4 && radius <= 24) spec = "orman " + tree + " " + radius;
                    }
                }
                case "ev" -> {
                    int s = args.length > 2 ? size(args[2]) : 1;
                    String pal = args.length > 3 ? PaleBuildPlugin.norm(args[3]) : "mese";
                    int floors = args.length > 4 ? Integer.parseInt(args[4]) : 1;
                    if (s >= 0 && floors >= 1 && floors <= 3 && (pal.equals("rastgele") || palettes.get(pal) != null))
                        spec = "ev " + s + " " + pal + " " + floors;
                }
                default -> { }
            }
        } catch (NumberFormatException ignored) { }
        if (spec == null) { usage(p); return; }

        ItemStack held = p.getInventory().getItemInMainHand();
        if (!held.getType().isAir() && read(held) == null && p.getInventory().firstEmpty() < 0) {
            p.sendMessage("Envanterinde boş yer aç."); return;
        }
        ItemStack item = new ItemStack(Material.BLAZE_ROD);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text("PaleBrush: " + String.join(" ", Arrays.copyOfRange(args, 1, args.length))));
        meta.getPersistentDataContainer().set(key, PersistentDataType.STRING, spec);
        item.setItemMeta(meta);
        if (held.getType().isAir() || read(held) != null) p.getInventory().setItemInMainHand(item);
        else p.getInventory().addItem(item);
        pathStart.remove(p.getUniqueId());
        p.sendMessage("Fırça hazır. Sağ tık: uygula. Sol tık: geri al."
                + (type.equals("yol") ? " Yol için nokta nokta tıkla, eğilip sağ tık yeni yol başlatır." : ""));
    }

    private void usage(Player p) {
        p.sendMessage("/pb brush yol <toprak|tas|karisik|tugla|blok,blok> [genişlik 1-9]");
        p.sendMessage("/pb brush agac <" + String.join("|", TreeGenerator.TYPES) + "|rastgele> [küçük|orta|büyük]");
        p.sendMessage("/pb brush orman <ağaç tipi|rastgele> [yarıçap 4-24]");
        p.sendMessage("/pb brush ev <küçük|orta|büyük> [palet|rastgele] [kat 1-3]");
    }

    List<String> complete(String[] args) {
        if (args.length == 2) return List.of("yol", "agac", "orman", "ev");
        String type = PaleBuildPlugin.norm(args[1]);
        List<String> o = new ArrayList<>();
        if (args.length == 3) {
            if (type.equals("yol")) o.addAll(PATHS.keySet());
            else if (type.equals("ev")) o.addAll(SIZES);
            else { o.addAll(TreeGenerator.TYPES); o.add("rastgele"); }
        } else if (args.length == 4) {
            if (type.equals("yol")) o = List.of("1", "3", "5");
            else if (type.equals("agac")) o = SIZES;
            else if (type.equals("orman")) o = List.of("8", "12", "16");
            else { o.addAll(palettes.names()); o.add("rastgele"); }
        } else if (args.length == 5 && type.equals("ev")) o = List.of("1", "2", "3");
        return o;
    }

    private String read(ItemStack item) {
        if (item == null || item.getType() != Material.BLAZE_ROD || !item.hasItemMeta()) return null;
        return item.getItemMeta().getPersistentDataContainer().get(key, PersistentDataType.STRING);
    }

    @EventHandler
    public void onUse(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND || e.getAction() == Action.PHYSICAL) return;
        String spec = read(e.getItem());
        if (spec == null) return;
        e.setCancelled(true);
        Player p = e.getPlayer();
        if (!p.hasPermission("palebuild.use")) return;
        long now = System.currentTimeMillis();
        if (now - lastClick.getOrDefault(p.getUniqueId(), 0L) < 350) return;
        lastClick.put(p.getUniqueId(), now);

        if (e.getAction() == Action.LEFT_CLICK_AIR || e.getAction() == Action.LEFT_CLICK_BLOCK) {
            pathStart.remove(p.getUniqueId());
            plugin.undo(p);
            return;
        }
        if (plugin.busy(p)) { p.sendMessage("Önceki inşa sürüyor."); return; }
        Block target = p.getTargetBlockExact(120, FluidCollisionMode.NEVER);
        if (target == null) { p.sendMessage("Bir bloğa bakmalısın."); return; }
        // çimen, çiçek ve yaprakların altındaki zemini bul
        while (target.getY() > target.getWorld().getMinHeight() && !ground(target)) target = target.getRelative(BlockFace.DOWN);

        String[] a = spec.split(" ");
        switch (a[0]) {
            case "yol" -> path(p, target, a[1], Integer.parseInt(a[2]));
            case "agac" -> {
                Map<Block,BlockData> out = new LinkedHashMap<>();
                tree(out, target.getRelative(BlockFace.UP), a[1], Integer.parseInt(a[2]));
                plugin.apply(p, out, true);
            }
            case "orman" -> forest(p, target, a[1], Integer.parseInt(a[2]));
            case "ev" -> {
                long seed = ThreadLocalRandom.current().nextLong(1_000_000);
                String pal = a[2].equals("rastgele") ? palettes.randomName(seed) : a[2];
                if (palettes.get(pal) == null) { p.sendMessage("Bu palet artık yok."); return; }
                HouseGenerator.House house = HouseGenerator.generate(
                        HouseGenerator.Size.values()[Integer.parseInt(a[1])], Integer.parseInt(a[3]), seed, palettes.get(pal));
                plugin.build(p, target.getRelative(BlockFace.UP), 0, house, seed, pal);
            }
            default -> { }
        }
    }

    private static boolean ground(Block b) {
        String n = b.getType().getKey().getKey();
        return b.getType().isSolid() && !n.endsWith("_leaves") && !n.endsWith("_log");
    }

    /** Sadece boşluğa, bitkiye ve yaprağa yazar; yapıları bozmaz. */
    private void tree(Map<Block,BlockData> out, Block base, String type, int size) {
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        String t = type.equals("rastgele") ? TreeGenerator.TYPES.get(rnd.nextInt(TreeGenerator.TYPES.size())) : type;
        World w = base.getWorld();
        TreeGenerator.generate(t, size, rnd.nextLong()).forEach((pos, state) -> {
            int y = base.getY() + pos.y();
            if (y < w.getMinHeight() || y >= w.getMaxHeight()) return;
            Block b = w.getBlockAt(base.getX() + pos.x(), y, base.getZ() + pos.z());
            if (b.isPassable() || b.getType().getKey().getKey().endsWith("_leaves"))
                out.put(b, plugin.getServer().createBlockData("minecraft:" + state));
        });
    }

    private void forest(Player p, Block center, String type, int radius) {
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        Map<Block,BlockData> out = new LinkedHashMap<>();
        List<int[]> spots = new ArrayList<>();
        int goal = Math.max(2, radius * radius / 30);
        for (int tries = 0; tries < goal * 12 && spots.size() < goal; tries++) {
            int dx = rnd.nextInt(-radius, radius + 1), dz = rnd.nextInt(-radius, radius + 1);
            if (dx*dx + dz*dz > radius*radius) continue;
            if (spots.stream().anyMatch(s -> Math.abs(s[0]-dx) + Math.abs(s[1]-dz) < 7)) continue;
            Block g = surface(center.getWorld(), center.getX()+dx, center.getY(), center.getZ()+dz);
            if (g == null) continue;
            Material m = g.getType();
            if (m != Material.GRASS_BLOCK && m != Material.DIRT && m != Material.PODZOL && m != Material.COARSE_DIRT) continue;
            spots.add(new int[]{dx, dz});
            tree(out, g.getRelative(BlockFace.UP), type, rnd.nextInt(2));
        }
        if (out.isEmpty()) { p.sendMessage("Burada ağaç dikecek toprak yok."); return; }
        plugin.apply(p, out, false);
    }

    private static Block surface(World w, int x, int y, int z) {
        for (int yy = Math.min(y+8, w.getMaxHeight()-1); yy >= Math.max(y-8, w.getMinHeight()); yy--) {
            Block b = w.getBlockAt(x, yy, z);
            if (ground(b)) return b;
        }
        return null;
    }

    private void path(Player p, Block target, String spec, int width) {
        Block start = pathStart.get(p.getUniqueId());
        if (start == null || p.isSneaking() || !start.getWorld().equals(target.getWorld())) {
            pathStart.put(p.getUniqueId(), target);
            p.sendMessage("Başlangıç noktası seçildi. Sıradaki noktaya sağ tıkla.");
            return;
        }
        List<String> blocks = pathBlocks(spec);
        if (blocks == null) return;
        double dx = target.getX()-start.getX(), dz = target.getZ()-start.getZ();
        double len = Math.max(Math.abs(dx), Math.abs(dz));
        if (len > 128) { p.sendMessage("Noktalar çok uzak (en fazla 128)."); return; }

        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        Map<Block,BlockData> out = new LinkedHashMap<>();
        Set<Long> seen = new HashSet<>();
        int reach = width / 2 + 1;
        int steps = (int)Math.ceil(len) * 2 + 1;
        for (int i = 0; i <= steps; i++) {
            double t = (double)i / steps;
            double cx = start.getX() + dx*t, cz = start.getZ() + dz*t;
            int cy = (int)Math.round(start.getY() + (target.getY()-start.getY())*t);
            for (int ox = -reach; ox <= reach; ox++) for (int oz = -reach; oz <= reach; oz++) {
                int x = (int)Math.round(cx)+ox, z = (int)Math.round(cz)+oz;
                double dist = Math.hypot(x-cx, z-cz);
                if (dist > width/2.0 + 0.2) continue;
                if (!seen.add(((long)x << 32) ^ (z & 0xffffffffL))) continue;
                // geniş yollarda kenarları hafif dağıt
                if (width >= 3 && dist > width/2.0 - 0.5 && rnd.nextInt(100) < 30) continue;
                Block g = surface(target.getWorld(), x, cy, z);
                if (g == null || !pavable(g)) continue;
                out.put(g, plugin.getServer().createBlockData("minecraft:" + blocks.get(rnd.nextInt(blocks.size()))));
                for (int up = 1; up <= 2; up++) {
                    Block above = g.getRelative(0, up, 0);
                    if (above.isPassable() && !above.getType().isAir() && !above.isLiquid())
                        out.put(above, plugin.getServer().createBlockData("minecraft:air"));
                }
            }
        }
        pathStart.put(p.getUniqueId(), target);
        plugin.apply(p, out, false);
    }

    /** Ağaç gövdesi ve yapı bloklarının üstü boyanmaz. */
    private static boolean pavable(Block g) {
        String n = g.getType().getKey().getKey();
        return !(n.endsWith("_planks") || n.endsWith("_stairs") || n.endsWith("_slab")
                || g.getRelative(BlockFace.UP).getType().getKey().getKey().endsWith("_log"));
    }
}

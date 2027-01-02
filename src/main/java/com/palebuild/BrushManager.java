package com.palebuild;

import net.kyori.adventure.text.Component;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.structure.StructureRotation;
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
    private static final List<String> SIZES = List.of("küçük", "orta", "büyük");

    private final PaleBuildPlugin plugin;
    private final PaletteManager palettes;
    private final NamespacedKey key;
    private final Map<UUID,List<Block>> points = new HashMap<>();
    private final Map<UUID,Long> lastClick = new HashMap<>();

    BrushManager(PaleBuildPlugin plugin, PaletteManager palettes) {
        this.plugin = plugin; this.palettes = palettes;
        this.key = new NamespacedKey(plugin, "brush");
    }

    private static int size(String s) {
        return switch (PaleBuildPlugin.norm(s)) { case "kucuk" -> 0; case "orta" -> 1; case "buyuk" -> 2; default -> -1; };
    }

    private static boolean validPath(String spec) {
        if (PathGenerator.themes().contains(spec)) return true;
        for (String s : spec.split(",", -1)) {
            Material mat = Material.matchMaterial(s);
            if (mat == null || !mat.isBlock() || !mat.isSolid() || !mat.getKey().getKey().equals(s)) return false;
        }
        return true;
    }

    void command(Player p, String[] args) {
        String type = args.length > 1 ? PaleBuildPlugin.norm(args[1]) : "";
        if (type.equals("kapat")) { unload(p); return; }
        String spec = null;
        try {
            switch (type) {
                case "yol" -> {
                    String pal = args.length > 2 ? args[2].toLowerCase(Locale.ROOT) : "doga";
                    int width = args.length > 3 ? Integer.parseInt(args[3]) : 3;
                    if (validPath(pal) && width >= 1 && width <= 9) spec = "yol " + pal + " " + width;
                }
                case "kaya" -> {
                    int s = args.length > 2 ? size(args[2]) : 1;
                    String rock = args.length > 3 ? PaleBuildPlugin.norm(args[3]) : "tas";
                    if (s >= 0 && RockGenerator.types().contains(rock)) spec = "kaya " + rock + " " + s;
                }
                case "sur", "kapi" -> {
                    int s = args.length > 2 ? size(args[2]) : 0;
                    String style = args.length > 3 ? PaleBuildPlugin.norm(args[3]) : "tas";
                    if ((s == 0 || s == 2) && WallGenerator.styles().contains(style)) spec = type + " " + style + " " + s;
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
        ItemStack item = held.getType().isAir() ? new ItemStack(Material.BLAZE_ROD) : held;
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text("PaleBrush: " + String.join(" ", Arrays.copyOfRange(args, 1, args.length))));
        meta.getPersistentDataContainer().set(key, PersistentDataType.STRING, spec);
        item.setItemMeta(meta);
        p.getInventory().setItemInMainHand(item);
        points.remove(p.getUniqueId());
        p.sendMessage("Fırça hazır. Sağ tık: uygula. Sol tık: geri al."
                + (type.equals("yol") || type.equals("sur") ? " Noktaları sağ tıkla seç, bitirmek için eğilip sağ tıkla." : "")
                + (type.equals("sur") ? " Süslü yüz, bitirirken durduğun tarafa bakar." : "")
                + " Kaldırmak için: /pb brush kapat");
    }

    private void unload(Player p) {
        ItemStack held = p.getInventory().getItemInMainHand();
        if (read(held) == null) { p.sendMessage("Elindeki eşyada fırça yok."); return; }
        ItemMeta meta = held.getItemMeta();
        meta.getPersistentDataContainer().remove(key);
        meta.displayName(null);
        held.setItemMeta(meta);
        p.getInventory().setItemInMainHand(held);
        points.remove(p.getUniqueId());
        p.sendMessage("Fırça kaldırıldı.");
    }

    private void usage(Player p) {
        p.sendMessage("/pb brush yol <" + String.join("|", PathGenerator.themes()) + "|blok,blok> [genişlik 1-9]");
        p.sendMessage("/pb brush kaya <küçük|orta|büyük> [" + String.join("|", RockGenerator.types()) + "]");
        p.sendMessage("/pb brush sur <küçük|büyük> [" + String.join("|", WallGenerator.styles()) + "]");
        p.sendMessage("/pb brush kapi <küçük|büyük> [stil]");
        p.sendMessage("/pb brush kapat");
        p.sendMessage("/pb brush agac <" + String.join("|", TreeGenerator.TYPES) + "|rastgele> [küçük|orta|büyük]");
        p.sendMessage("/pb brush orman <ağaç tipi|rastgele> [yarıçap 4-24]");
        p.sendMessage("/pb brush ev <küçük|orta|büyük> [palet|rastgele] [kat 1-3]");
    }

    List<String> complete(String[] args) {
        if (args.length == 2) return List.of("yol", "sur", "kapi", "agac", "orman", "ev", "kaya", "kapat");
        String type = PaleBuildPlugin.norm(args[1]);
        List<String> o = new ArrayList<>();
        if (args.length == 3) {
            if (type.equals("yol")) o.addAll(PathGenerator.themes());
            else if (type.equals("ev") || type.equals("kaya")) o.addAll(SIZES);
            else if (type.equals("sur") || type.equals("kapi")) o.addAll(List.of("küçük", "büyük"));
            else { o.addAll(TreeGenerator.TYPES); o.add("rastgele"); }
        } else if (args.length == 4) {
            if (type.equals("yol")) o = List.of("1", "3", "5");
            else if (type.equals("kaya")) o = RockGenerator.types();
            else if (type.equals("sur") || type.equals("kapi")) o = WallGenerator.styles();
            else if (type.equals("agac")) o = SIZES;
            else if (type.equals("orman")) o = List.of("8", "12", "16");
            else { o.addAll(palettes.names()); o.add("rastgele"); }
        } else if (args.length == 5 && type.equals("ev")) o = List.of("1", "2", "3");
        return o;
    }

    private String read(ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) return null;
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
            points.remove(p.getUniqueId());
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
            case "sur" -> wall(p, target, a[1], a[2].equals("2"));
            case "kapi" -> gate(p, target, a[1], a[2].equals("2"));
            case "kaya" -> rock(p, target.getRelative(BlockFace.UP), a[1], Integer.parseInt(a[2]));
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

    /** Noktaları toplar; eğilip sağ tıklanınca listeyi döner. */
    private List<int[]> collect(Player p, Block target) {
        List<Block> list = points.computeIfAbsent(p.getUniqueId(), k -> new ArrayList<>());
        if (!list.isEmpty() && !list.get(0).getWorld().equals(target.getWorld())) list.clear();
        if (!p.isSneaking()) {
            if (!list.isEmpty()) {
                Block last = list.get(list.size()-1);
                if (Math.hypot(target.getX()-last.getX(), target.getZ()-last.getZ()) > 128) { p.sendMessage("Nokta çok uzak (en fazla 128)."); return null; }
                if (last.getX() == target.getX() && last.getZ() == target.getZ()) return null;
            }
            if (list.size() >= 30) { p.sendMessage("En fazla 30 nokta. Eğilip sağ tıkla."); return null; }
            list.add(target);
            p.spawnParticle(Particle.HAPPY_VILLAGER, target.getLocation().add(0.5, 1.3, 0.5), 12, 0.2, 0.3, 0.2);
            p.sendMessage("Nokta " + list.size() + " seçildi.");
            return null;
        }
        if (list.size() < 2) { p.sendMessage("Önce en az 2 nokta seç."); return null; }
        points.remove(p.getUniqueId());
        return list.stream().map(b -> new int[]{b.getX(), b.getY(), b.getZ()}).toList();
    }

    private void path(Player p, Block target, String spec, int width) {
        List<int[]> pts = collect(p, target);
        if (pts == null) return;
        World world = target.getWorld();
        Map<Block,BlockData> out = new LinkedHashMap<>();
        for (PathGenerator.Column c : PathGenerator.generate(pts, width, spec, ThreadLocalRandom.current().nextLong())) {
            Block g = surface(world, c.x(), c.y(), c.z());
            if (g == null || !pavable(g)) continue;
            if (c.ground() != null) out.put(g, data(c.ground()));
            for (int i = 0; i < c.above().length; i++) {
                Block b = g.getRelative(0, i+1, 0);
                if (!b.isPassable() || b.isLiquid()) break;
                if (c.above()[i] != null) out.put(b, data(c.above()[i]));
                else if (i < 2 && !b.getType().isAir()) out.put(b, data("air"));
            }
        }
        plugin.apply(p, out, false);
    }

    /** Yapı yerleştirirken ezilmesine izin verilen bloklar. */
    private static boolean replaceable(Block b) {
        String n = b.getType().getKey().getKey();
        return b.isPassable() || n.endsWith("_leaves") || NATURAL.contains(n);
    }

    private void wall(Player p, Block target, String style, boolean big) {
        List<int[]> pts = collect(p, target);
        if (pts == null) return;
        World w = target.getWorld();
        Map<HouseGenerator.Pos,String> blocks = WallGenerator.wall(pts, big, style,
                p.getLocation().getX(), p.getLocation().getZ(), ThreadLocalRandom.current().nextLong());
        if (blocks.size() > 150_000) { p.sendMessage("Sur çok büyük, daha az nokta seç."); return; }
        Map<Block,BlockData> out = new LinkedHashMap<>();
        Map<Long,int[]> lowest = new HashMap<>();
        blocks.forEach((pos, state) -> {
            if (pos.y() < w.getMinHeight() || pos.y() >= w.getMaxHeight()) return;
            Block b = w.getBlockAt(pos.x(), pos.y(), pos.z());
            // mevcut yapıları bozma
            if (!replaceable(b)) return;
            out.put(b, data(state));
            if (!state.equals("air")) lowest.merge(((long)pos.x()<<32) ^ (pos.z() & 0xffffffffL),
                    new int[]{pos.x(), pos.y(), pos.z()}, (o, n) -> n[1] < o[1] ? n : o);
        });
        // eğimli arazide temeli zemine indir
        for (int[] c : lowest.values()) {
            BlockData fill = out.get(w.getBlockAt(c[0], c[1], c[2]));
            for (int y = c[1]-1; y >= Math.max(w.getMinHeight(), c[1]-8); y--) {
                Block b = w.getBlockAt(c[0], y, c[2]);
                if (!b.isPassable()) break;
                if (fill.getMaterial().isOccluding()) out.put(b, fill);
                else out.put(b, data(style.equals("koyu") ? "cobbled_deepslate" : style.equals("kum") ? "sandstone" : "cobblestone"));
            }
        }
        plugin.apply(p, out, false);
    }

    private void gate(Player p, Block ground, String style, boolean big) {
        StructureRotation rot = switch (p.getFacing()) {
            case WEST -> StructureRotation.CLOCKWISE_90;
            case NORTH -> StructureRotation.CLOCKWISE_180;
            case EAST -> StructureRotation.COUNTERCLOCKWISE_90;
            default -> StructureRotation.NONE;
        };
        World w = ground.getWorld();
        Map<Block,BlockData> out = new LinkedHashMap<>();
        WallGenerator.gate(big, style, ThreadLocalRandom.current().nextLong()).forEach((pos, state) -> {
            int x = pos.x(), z = pos.z();
            int rx = x, rz = z;
            switch (rot) {
                case CLOCKWISE_90 -> { rx = -z; rz = x; }
                case CLOCKWISE_180 -> { rx = -x; rz = -z; }
                case COUNTERCLOCKWISE_90 -> { rx = z; rz = -x; }
                default -> { }
            }
            int y = ground.getY() + pos.y();
            if (y < w.getMinHeight() || y >= w.getMaxHeight()) return;
            BlockData d = data(state);
            d.rotate(rot);
            out.put(w.getBlockAt(ground.getX()+rx, y, ground.getZ()+rz), d);
        });
        plugin.apply(p, out, true);
    }

    private BlockData data(String state) { return plugin.getServer().createBlockData("minecraft:" + state); }

    private void rock(Player p, Block base, String type, int size) {
        World w = base.getWorld();
        Map<Block,BlockData> out = new LinkedHashMap<>();
        RockGenerator.generate(type, size, ThreadLocalRandom.current().nextLong()).forEach((pos, state) -> {
            int y = base.getY() + pos.y();
            if (y < w.getMinHeight() || y >= w.getMaxHeight()) return;
            Block b = w.getBlockAt(base.getX() + pos.x(), y, base.getZ() + pos.z());
            // gömülü kısım doğal zemine, üst kısım sadece boşluğa ve bitkiye
            String n = b.getType().getKey().getKey();
            if (b.isPassable() || n.endsWith("_leaves") || (pos.y() < 0 && NATURAL.contains(n))) out.put(b, data(state));
        });
        plugin.apply(p, out, true);
    }

    private static final Set<String> NATURAL = Set.of("grass_block", "dirt", "coarse_dirt", "podzol", "stone", "sand",
            "gravel", "moss_block", "andesite", "sandstone");

    /** Ağaç gövdesi ve yapı bloklarının üstü boyanmaz. */
    private static boolean pavable(Block g) {
        String n = g.getType().getKey().getKey();
        return !(n.endsWith("_planks") || n.endsWith("_stairs") || n.endsWith("_slab")
                || g.getRelative(BlockFace.UP).getType().getKey().getKey().endsWith("_log"));
    }
}

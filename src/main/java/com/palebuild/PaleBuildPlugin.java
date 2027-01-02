package com.palebuild;

import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.structure.StructureRotation;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

public final class PaleBuildPlugin extends JavaPlugin {
    private PaletteManager palettes;
    private BrushManager brushes;
    private record Change(Block block, BlockData data) {}
    private final Map<UUID, Deque<List<Change>>> history = new HashMap<>();
    private final Map<UUID, BukkitTask> running = new HashMap<>();

    @Override
    public void onEnable() {
        saveDefaultConfig();
        palettes = new PaletteManager(this);
        getServer().getPluginManager().registerEvents(palettes, this);
        brushes = new BrushManager(this, palettes);
        getServer().getPluginManager().registerEvents(brushes, this);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player p)) { sender.sendMessage("Bu komut sadece oyun içinden kullanılır."); return true; }
        if (args.length >= 1 && args[0].equalsIgnoreCase("undo")) { undo(p); return true; }
        if (args.length >= 1 && args[0].equalsIgnoreCase("palet")) { palettes.command(p, args); return true; }
        if (args.length >= 1 && args[0].equalsIgnoreCase("brush")) { brushes.command(p, args); return true; }
        if (args.length < 2 || !args[0].equalsIgnoreCase("ev")) { usage(p); return true; }

        HouseGenerator.Size size = switch (norm(args[1])) {
            case "kucuk" -> HouseGenerator.Size.KUCUK;
            case "orta" -> HouseGenerator.Size.ORTA;
            case "buyuk" -> HouseGenerator.Size.BUYUK;
            default -> null;
        };
        if (size == null) { usage(p); return true; }

        int floors = 1;
        long seed = ThreadLocalRandom.current().nextLong(1_000_000);
        String paletteName = "mese";
        for (int i = 2; i < args.length; i++) {
            String v = norm(args[i]);
            try {
                if (v.startsWith("seed:")) seed = Long.parseLong(v.substring(5));
                else if (v.matches("\\d+")) floors = Integer.parseInt(v);
                else if (v.equals("rastgele") || palettes.get(v) != null) paletteName = v;
                else { p.sendMessage("Böyle bir palet yok: " + args[i] + " (/pb palet liste)"); return true; }
            } catch (NumberFormatException e) {
                p.sendMessage("Anlaşılmayan değer: " + args[i]); return true;
            }
        }
        if (floors < 1 || floors > 3) { p.sendMessage("Kat sayısı 1-3 arası olmalı."); return true; }
        if (running.containsKey(p.getUniqueId())) { p.sendMessage("Önceki ev hâlâ yapılıyor. /pb undo ile iptal edebilirsin."); return true; }

        if (paletteName.equals("rastgele")) paletteName = palettes.randomName(seed);
        build(p, p.getLocation().getBlock(), 2, HouseGenerator.generate(size, floors, seed, palettes.get(paletteName)), seed, paletteName);
        return true;
    }

    /** origin: evin önündeki nokta; gap: o noktayla ev arasındaki boşluk. */
    void build(Player p, Block origin, int gap, HouseGenerator.House house, long seed, String paletteName) {
        // Oyuncunun baktığı yön: ev önüne kurulur, kapı oyuncuya bakar
        StructureRotation rot = switch (p.getFacing()) {
            case WEST -> StructureRotation.CLOCKWISE_90;
            case NORTH -> StructureRotation.CLOCKWISE_180;
            case EAST -> StructureRotation.COUNTERCLOCKWISE_90;
            default -> StructureRotation.NONE;
        };
        World world = p.getWorld();

        var entries = new ArrayList<>(house.blocks().entrySet());
        entries.sort(Comparator.comparingInt(e -> e.getKey().y()));

        Map<Block,BlockData> out = new LinkedHashMap<>();
        for (var e : entries) {
            int x = e.getKey().x() - house.width() / 2;
            int z = e.getKey().z() + house.front() + gap;
            int rx = x, rz = z;
            switch (rot) {
                case CLOCKWISE_90 -> { rx = -z; rz = x; }
                case CLOCKWISE_180 -> { rx = -x; rz = -z; }
                case COUNTERCLOCKWISE_90 -> { rx = z; rz = -x; }
                default -> { }
            }
            int y = origin.getY() + e.getKey().y();
            if (y < world.getMinHeight() || y >= world.getMaxHeight()) {
                p.sendMessage("Ev dünya yükseklik sınırını aşıyor."); return;
            }
            Block b = world.getBlockAt(origin.getX() + rx, y, origin.getZ() + rz);
            BlockData data;
            try { data = Bukkit.createBlockData("minecraft:" + e.getValue()); }
            catch (IllegalArgumentException ex) {
                p.sendMessage("Paletteki blok kullanılamadı: " + e.getValue()); return;
            }
            data.rotate(rot);
            out.put(b, data);
        }

        p.sendMessage("PaleBuild: seed:" + seed + " palet:" + paletteName + " (" + house.shape() + ")");
        apply(p, out, true);
    }

    boolean busy(Player p) { return running.containsKey(p.getUniqueId()); }

    /** Blokları yerleştirir ve geri alınabilmesi için eski hallerini saklar. */
    void apply(Player p, Map<Block,BlockData> out, boolean animate) {
        List<Change> before = new ArrayList<>();
        List<Change> after = new ArrayList<>();
        out.forEach((b, data) -> {
            before.add(new Change(b, b.getBlockData()));
            after.add(new Change(b, data));
        });
        UUID id = p.getUniqueId();
        Deque<List<Change>> stack = history.computeIfAbsent(id, k -> new ArrayDeque<>());
        stack.push(before);
        while (stack.size() > Math.max(1, getConfig().getInt("undo-limit", 200))) stack.removeLast();

        int perTick = animate ? getConfig().getInt("blocks-per-tick", 8) : 0;
        boolean sound = getConfig().getBoolean("build-sound", true);
        if (perTick <= 0) { after.forEach(c -> c.block().setBlockData(c.data(), false)); return; }

        running.put(id, new BukkitRunnable() {
            int i = 0;
            @Override
            public void run() {
                int placed = 0;
                while (i < after.size() && placed < perTick) {
                    Change c = after.get(i++);
                    // Zaten aynı olan bloklar (ör. hava) animasyonu yavaşlatmasın
                    if (c.block().getBlockData().equals(c.data())) continue;
                    c.block().setBlockData(c.data(), false);
                    // tick başına tek ses
                    if (sound && placed == 0 && !c.data().getMaterial().isAir())
                        c.block().getWorld().playSound(c.block().getLocation(),
                                c.data().getSoundGroup().getPlaceSound(), 0.8f, 1f);
                    placed++;
                }
                if (i >= after.size()) { cancel(); running.remove(id); }
            }
        }.runTaskTimer(this, 1L, 1L));
    }

    void undo(Player p) {
        BukkitTask task = running.remove(p.getUniqueId());
        if (task != null) task.cancel();
        Deque<List<Change>> stack = history.get(p.getUniqueId());
        if (stack == null || stack.isEmpty()) { p.sendMessage("Geri alınacak bir şey yok."); return; }
        List<Change> changes = stack.pop();
        for (int i = changes.size() - 1; i >= 0; i--)
            changes.get(i).block().setBlockData(changes.get(i).data(), false);
        p.sendMessage("Son işlem geri alındı. (kalan: " + stack.size() + ")");
    }

    static String norm(String s) {
        return s.toLowerCase(Locale.forLanguageTag("tr"))
                .replace('ü', 'u').replace('ç', 'c').replace('ş', 's')
                .replace('ı', 'i').replace('ö', 'o').replace('ğ', 'g');
    }

    private void usage(Player p) {
        p.sendMessage("/pb ev <küçük|orta|büyük> [palet|rastgele] [kat 1-3] [seed:123]");
        p.sendMessage("/pb palet <liste|olustur|duzenle|ayarla|sil>");
        p.sendMessage("/pb brush <yol|agac|orman|ev|kaya|kapat>");
        p.sendMessage("/pb undo");
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command c, String label, String[] args) {
        List<String> o = new ArrayList<>();
        if (args.length == 1) o = List.of("ev", "palet", "brush", "undo");
        else if (args[0].equalsIgnoreCase("brush")) o = brushes.complete(args);
        else if (args[0].equalsIgnoreCase("ev")) {
            if (args.length == 2) o = List.of("küçük", "orta", "büyük");
            else { o.addAll(palettes.names()); o.addAll(List.of("rastgele", "1", "2", "3", "seed:")); }
        } else if (args[0].equalsIgnoreCase("palet")) o = palettes.complete(args);
        String last = args[args.length - 1];
        return o.stream().filter(v -> v.startsWith(last)).toList();
    }
}

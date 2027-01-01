package com.palebuild;

import com.palebuild.Palette.Role;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.io.File;
import java.io.IOException;
import java.util.*;

/** Paletleri saklar, komutları ve sandık editörünü yönetir. */
final class PaletteManager implements Listener {
    /** Editör: satır başına 2 rol; her rol için etiket + 3 blok yuvası. */
    private static final class Editor implements InventoryHolder {
        final String name;
        Inventory inv;
        Editor(String name) { this.name = name; }
        @Override public Inventory getInventory() { return inv; }
    }

    private final PaleBuildPlugin plugin;
    private final File file;
    private final Map<String,Palette> custom = new LinkedHashMap<>();

    PaletteManager(PaleBuildPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "palettes.yml");
        load();
    }

    Palette get(String name) {
        Palette b = Palette.BUILTIN.get(name);
        return b != null ? b : custom.get(name);
    }

    List<String> names() {
        List<String> l = new ArrayList<>(Palette.BUILTIN.keySet());
        l.addAll(custom.keySet());
        return l;
    }

    String randomName(long seed) {
        List<String> l = names();
        return l.get(new Random(seed * 31 + 7).nextInt(l.size()));
    }

    private void load() {
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        for (String name : y.getKeys(false)) {
            ConfigurationSection s = y.getConfigurationSection(name);
            if (s == null || Palette.BUILTIN.containsKey(name)) continue;
            Palette p = new Palette();
            for (Role role : Role.values()) {
                List<String> ok = new ArrayList<>();
                for (String block : s.getStringList(role.id)) {
                    Material m = Material.matchMaterial(block);
                    if (m != null && problem(role, m) == null) ok.add(block);
                    else plugin.getLogger().warning("Palet " + name + ": geçersiz blok " + block);
                }
                p.set(role, ok);
            }
            custom.put(name, p);
        }
    }

    private void save() {
        YamlConfiguration y = new YamlConfiguration();
        custom.forEach((name, p) -> {
            y.createSection(name);
            for (Role role : Role.values()) y.set(name + "." + role.id, p.raw(role));
        });
        try { y.save(file); }
        catch (IOException e) { plugin.getLogger().warning("palettes.yml kaydedilemedi: " + e.getMessage()); }
    }

    /** Blok bu role uymuyorsa sebebini döner. */
    private static String problem(Role role, Material m) {
        if (!m.isBlock() || m.isAir()) return "blok değil";
        String n = m.getKey().getKey();
        switch (role) {
            case CATI, KENAR -> {
                String f = Palette.family(n);
                if (Material.matchMaterial(f + "_stairs") == null || Material.matchMaterial(f + "_slab") == null)
                    return "merdiveni ve yarım bloğu yok";
            }
            case KAPI -> { if (!n.endsWith("_door")) return "kapı değil"; }
            case CAM, BITKI -> { }
            default -> { if (!m.isSolid() || n.endsWith("_door")) return "tam blok seçmelisin"; }
        }
        return null;
    }

    void command(Player p, String[] args) {
        String sub = args.length > 1 ? PaleBuildPlugin.norm(args[1]) : "";
        if (sub.equals("liste")) { p.sendMessage("Paletler: " + String.join(", ", names())); return; }
        if (args.length < 3) {
            p.sendMessage("/pb palet liste");
            p.sendMessage("/pb palet olustur|duzenle|sil <isim>");
            p.sendMessage("/pb palet ayarla <isim> <rol> <blok> [blok] [blok]");
            return;
        }
        String name = args[2].toLowerCase(Locale.ROOT);
        if (sub.equals("olustur")) {
            if (!name.matches("[a-z0-9_]{1,24}") || name.equals("rastgele")) { p.sendMessage("İsimde sadece a-z, 0-9 ve _ kullan."); return; }
            if (get(name) != null) { p.sendMessage("Bu isimde palet zaten var."); return; }
            Palette copy = new Palette();
            for (Role role : Role.values()) copy.set(role, Palette.MESE.get(role));
            custom.put(name, copy);
            save();
            open(p, name);
            return;
        }
        Palette pal = custom.get(name);
        if (pal == null) { p.sendMessage("Bu isimde özel palet yok (hazır paletler değiştirilemez)."); return; }
        switch (sub) {
            case "duzenle" -> open(p, name);
            case "sil" -> { custom.remove(name); save(); p.sendMessage("Palet silindi: " + name); }
            case "ayarla" -> {
                Role role = args.length > 4 ? Role.of(PaleBuildPlugin.norm(args[3])) : null;
                if (role == null) { p.sendMessage("Rol ve en az bir blok yaz."); return; }
                List<String> blocks = new ArrayList<>();
                for (int i = 4; i < args.length && blocks.size() < Palette.MAX; i++) {
                    Material m = Material.matchMaterial(args[i]);
                    String why = m == null ? "böyle bir blok yok" : problem(role, m);
                    if (why != null) { p.sendMessage(args[i] + ": " + why); return; }
                    blocks.add(m.getKey().getKey());
                }
                pal.set(role, blocks);
                save();
                p.sendMessage(name + " / " + role.id + " = " + String.join(", ", blocks));
            }
            default -> p.sendMessage("Bilinmeyen alt komut.");
        }
    }

    List<String> complete(String[] args) {
        if (args.length == 2) return List.of("liste", "olustur", "duzenle", "ayarla", "sil");
        if (args.length == 3) return new ArrayList<>(custom.keySet());
        if (!args[1].equalsIgnoreCase("ayarla")) return List.of();
        if (args.length == 4) return Arrays.stream(Role.values()).map(r -> r.id).toList();
        String last = args[args.length - 1];
        return Arrays.stream(Material.values()).filter(m -> !m.name().startsWith("LEGACY_") && m.isBlock())
                .map(m -> m.getKey().getKey()).filter(n -> n.startsWith(last)).limit(50).toList();
    }

    private static int slot(Role role, int i) {
        int o = role.ordinal();
        return (o / 2) * 9 + (o % 2 == 0 ? 0 : 5) + i;
    }

    private void open(Player p, String name) {
        Editor ed = new Editor(name);
        ed.inv = Bukkit.createInventory(ed, 54, Component.text("Palet: " + name));
        Palette pal = custom.get(name);
        for (Role role : Role.values()) {
            ItemStack label = new ItemStack(Material.PAPER);
            ItemMeta meta = label.getItemMeta();
            meta.displayName(Component.text(role.id.toUpperCase(Locale.ROOT) + " →"));
            label.setItemMeta(meta);
            ed.inv.setItem(slot(role, 0), label);
            List<String> blocks = pal.raw(role);
            for (int i = 0; i < blocks.size(); i++) {
                Material m = Material.matchMaterial(blocks.get(i));
                if (m != null && m.isItem()) ed.inv.setItem(slot(role, i + 1), new ItemStack(m));
            }
        }
        p.openInventory(ed.inv);
        p.sendMessage("Envanterinden bir blok al, yuvaya tıkla. Boş elle tıklarsan yuva silinir. Eşyan harcanmaz.");
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof Editor ed)) return;
        int raw = e.getRawSlot();
        if (raw < 0 || raw >= 54) {
            // kendi envanteri serbest; ama editöre eşya taşıyan tıklamalar kapalı
            if (e.isShiftClick() || e.getClick() == ClickType.DOUBLE_CLICK) e.setCancelled(true);
            return;
        }
        e.setCancelled(true);
        int col = raw % 9;
        int i = col >= 5 ? col - 5 : col;
        if (col == 4 || i == 0) return;
        Role role = Role.values()[(raw / 9) * 2 + (col >= 5 ? 1 : 0)];
        ItemStack cursor = e.getCursor();
        if (cursor == null || cursor.getType().isAir()) { ed.inv.setItem(raw, null); return; }
        String why = problem(role, cursor.getType());
        if (why != null) { e.getWhoClicked().sendMessage(role.id + ": " + why); return; }
        ed.inv.setItem(raw, new ItemStack(cursor.getType()));
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof Editor) e.setCancelled(true);
    }

    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        if (!(e.getInventory().getHolder() instanceof Editor ed)) return;
        Palette pal = custom.get(ed.name);
        if (pal == null) return;
        for (Role role : Role.values()) {
            List<String> blocks = new ArrayList<>();
            for (int i = 1; i <= Palette.MAX; i++) {
                ItemStack it = ed.inv.getItem(slot(role, i));
                if (it != null) blocks.add(it.getType().getKey().getKey());
            }
            pal.set(role, blocks);
        }
        save();
        e.getPlayer().sendMessage("Palet kaydedildi: " + ed.name + " (boş roller meşe paletinden alınır)");
    }
}

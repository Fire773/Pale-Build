package com.palebuild;

import com.palebuild.Palette.Role;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.HumanEntity;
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
        Role selected;
        Editor(String name) { this.name = name; }
        @Override public Inventory getInventory() { return inv; }
    }

    /** Palet listesi menüsü. */
    private static final class Menu implements InventoryHolder {
        final Map<Integer,String> slots = new HashMap<>();
        Inventory inv;
        @Override public Inventory getInventory() { return inv; }
    }
    private static final int NEW_SLOT = 49;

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
        if (sub.isEmpty()) { openMenu(p); return; }
        if (sub.equals("liste")) { p.sendMessage("Paletler: " + String.join(", ", names())); return; }
        if (args.length < 3) {
            p.sendMessage("/pb palet liste");
            p.sendMessage("/pb palet   (menü)");
            p.sendMessage("/pb palet olustur|duzenle|sil <isim>");
            p.sendMessage("/pb palet isim <eski> <yeni>");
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
            case "isim" -> {
                String to = args.length > 3 ? args[3].toLowerCase(Locale.ROOT) : "";
                if (!to.matches("[a-z0-9_]{1,24}") || to.equals("rastgele") || get(to) != null) { p.sendMessage("Bu yeni isim kullanılamaz."); return; }
                custom.remove(name); custom.put(to, pal); save();
                p.sendMessage("Yeni isim: " + to);
            }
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
        if (args.length == 2) return List.of("liste", "olustur", "duzenle", "ayarla", "sil", "isim");
        if (args.length == 3) return new ArrayList<>(custom.keySet());
        if (!args[1].equalsIgnoreCase("ayarla")) return List.of();
        if (args.length == 4) return Arrays.stream(Role.values()).map(r -> r.id).toList();
        String last = args[args.length - 1];
        return Arrays.stream(Material.values()).filter(m -> !m.name().startsWith("LEGACY_") && m.isBlock())
                .map(m -> m.getKey().getKey()).filter(n -> n.startsWith(last)).limit(50).toList();
    }

    private static ItemStack icon(Material m, String title, String... lore) {
        ItemStack item = new ItemStack(m);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text(title));
        meta.lore(Arrays.stream(lore).map(l -> (Component) Component.text(l)).toList());
        item.setItemMeta(meta);
        return item;
    }

    private void openMenu(Player p) {
        Menu menu = new Menu();
        menu.inv = Bukkit.createInventory(menu, 54, Component.text("PaleBuild paletleri"));
        int slot = 0;
        for (String name : names()) {
            if (slot >= 45) break;
            Material m = Material.matchMaterial(get(name).get(Role.DUVAR).get(0));
            boolean builtin = Palette.BUILTIN.containsKey(name);
            menu.inv.setItem(slot, icon(m != null && m.isItem() ? m : Material.PAPER, name,
                    builtin ? new String[]{"Hazır palet", "Tıkla: kopyasını düzenle"}
                            : new String[]{"Tıkla: düzenle", "Shift + sağ tık: sil"}));
            menu.slots.put(slot++, name);
        }
        menu.inv.setItem(NEW_SLOT, icon(Material.LIME_DYE, "Yeni palet", "Meşe kopyasıyla başlar"));
        p.openInventory(menu.inv);
    }

    private void createFrom(Player p, Palette source) {
        int n = 1;
        while (get("palet" + n) != null) n++;
        Palette copy = new Palette();
        for (Role role : Role.values()) copy.set(role, source.get(role));
        custom.put("palet" + n, copy);
        save();
        open(p, "palet" + n);
    }

    private void menuClick(InventoryClickEvent e, Menu menu) {
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p)) return;
        int raw = e.getRawSlot();
        String name = menu.slots.get(raw);
        ClickType click = e.getClick();
        // envanter değişikliği bir sonraki tick'te
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (raw == NEW_SLOT) createFrom(p, Palette.MESE);
            else if (name == null) return;
            else if (Palette.BUILTIN.containsKey(name)) createFrom(p, get(name));
            else if (click == ClickType.SHIFT_RIGHT) { custom.remove(name); save(); openMenu(p); }
            else if (custom.containsKey(name)) open(p, name);
        });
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
        p.sendMessage("Rol kağıdına tıkla, sonra envanterindeki bloklara tıkla. Dolu yuvaya boş elle tıklarsan silinir.");
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof Menu menu) { menuClick(e, menu); return; }
        if (!(e.getView().getTopInventory().getHolder() instanceof Editor ed)) return;
        int raw = e.getRawSlot();
        if (raw < 0 || raw >= 54) {
            // kendi envanteri serbest; ama editöre eşya taşıyan tıklamalar kapalı
            if (e.isShiftClick() || e.getClick() == ClickType.DOUBLE_CLICK) e.setCancelled(true);
            ItemStack clicked = e.getCurrentItem();
            if (ed.selected != null && e.getCursor().getType().isAir() && clicked != null && !clicked.getType().isAir()) {
                e.setCancelled(true);
                add(ed, ed.selected, clicked.getType(), e.getWhoClicked());
            }
            return;
        }
        e.setCancelled(true);
        int col = raw % 9;
        int i = col >= 5 ? col - 5 : col;
        if (col == 4) return;
        Role role = Role.values()[(raw / 9) * 2 + (col >= 5 ? 1 : 0)];
        if (i == 0) { select(ed, role); return; }
        ItemStack cursor = e.getCursor();
        if (cursor == null || cursor.getType().isAir()) { ed.inv.setItem(raw, null); return; }
        String why = problem(role, cursor.getType());
        if (why != null) { e.getWhoClicked().sendMessage(role.id + ": " + why); return; }
        ed.inv.setItem(raw, new ItemStack(cursor.getType()));
    }

    private void add(Editor ed, Role role, Material m, HumanEntity who) {
        String why = problem(role, m);
        if (why != null) { who.sendMessage(role.id + ": " + why); return; }
        for (int i = 1; i <= Palette.MAX; i++)
            if (ed.inv.getItem(slot(role, i)) == null) { ed.inv.setItem(slot(role, i), new ItemStack(m)); return; }
        who.sendMessage(role.id + " dolu. Önce bir yuvayı boşalt.");
    }

    /** Seçili rolün kağıdı parlar; tekrar tıklayınca seçim kalkar. */
    private void select(Editor ed, Role role) {
        ed.selected = ed.selected == role ? null : role;
        for (Role r : Role.values()) {
            ItemStack label = ed.inv.getItem(slot(r, 0));
            if (label == null) continue;
            ItemMeta meta = label.getItemMeta();
            meta.setEnchantmentGlintOverride(r == ed.selected);
            label.setItemMeta(meta);
            ed.inv.setItem(slot(r, 0), label);
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        InventoryHolder h = e.getView().getTopInventory().getHolder();
        if (h instanceof Editor || h instanceof Menu) e.setCancelled(true);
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

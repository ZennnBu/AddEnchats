package com.zennbu.addenchats;

import net.kyori.adventure.text.Component;
import org.bukkit.*;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.*;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.meta.trim.ArmorTrim;
import org.bukkit.inventory.meta.trim.TrimPattern;
import org.bukkit.inventory.meta.trim.TrimMaterial;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.IOException;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

public final class AddEnchats extends JavaPlugin implements Listener {
    private final Map<UUID, ItemStack> undo = new ConcurrentHashMap<>();
    private final Map<UUID, ItemStack[]> armorUndo = new ConcurrentHashMap<>();
    private final Map<UUID, List<Enchantment>> visibleEnchants = new ConcurrentHashMap<>();
    private final Map<UUID, List<Enchantment>> editorEnchants = new ConcurrentHashMap<>();
    private final Set<UUID> armorMode = ConcurrentHashMap.newKeySet();
    private final Set<UUID> editorMode = ConcurrentHashMap.newKeySet();
    private final Map<UUID, String> chatMode = new ConcurrentHashMap<>();
    private final Map<UUID, Enchantment> selected = new ConcurrentHashMap<>();
    private final Map<UUID, TrimPattern> selectedPattern = new ConcurrentHashMap<>();
    private final Map<UUID, String> search = new ConcurrentHashMap<>();
    private final Map<UUID, List<String>> history = new ConcurrentHashMap<>();
    private final Map<UUID, Map<Enchantment, Integer>> copiedEnchants = new ConcurrentHashMap<>();
    private final String prefix = ChatColor.GOLD + "AddEnchats " + ChatColor.DARK_GRAY + "» " + ChatColor.GRAY;

    @Override public void onEnable() {
        getServer().getPluginManager().registerEvents(this, this);
        Objects.requireNonNull(getCommand("adc")).setExecutor((sender, command, label, args) -> {
            if (!(sender instanceof Player p)) { sender.sendMessage("Players only."); return true; }
            if (!p.hasPermission("addenchats.admin")) { p.sendMessage(prefix + ChatColor.RED + "No permission."); return true; }
            if (args.length > 0 && args[0].equalsIgnoreCase("help")) {
                p.sendMessage(prefix + "/adc, /adc reload, /adc help, /adc undo"); return true;
            }
            if (args.length > 0 && args[0].equalsIgnoreCase("reload")) {
                reloadConfig(); p.sendMessage(prefix + "Config reloaded."); return true;
            }
            if (args.length > 0 && args[0].equalsIgnoreCase("undo")) { doUndo(p); return true; }
            if (p.getInventory().getItemInMainHand().getType().isAir()) {
                p.sendMessage(prefix + ChatColor.RED + "Pehle main hand mein item pakdo."); return true;
            }
            openMain(p); return true;
        });
        getLogger().info("AddEnchats enabled.");
    }

    @Override public void onDisable() { undo.clear(); chatMode.clear(); }

    private ItemStack icon(Material material, String name, String... lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text(ChatColor.GOLD + name));
        if (lore.length > 0) meta.lore(Arrays.stream(lore).map(s -> Component.text(ChatColor.GRAY + s)).toList());
        item.setItemMeta(meta); return item;
    }
    private void title(Inventory inv, String name) { }
    private void openMain(Player p) {
        Inventory inv = Bukkit.createInventory(new Menu("main"), 54, Component.text(ChatColor.BLACK + "AddEnchats » Admin"));
        ItemStack held = p.getInventory().getItemInMainHand();
        inv.setItem(4, held.clone());
        inv.setItem(10, icon(Material.ENCHANTED_BOOK, "Enchant Item", "Choose enchantments and levels"));
        inv.setItem(12, icon(Material.NETHERITE_CHESTPLATE, "Full Armor Enchant", "Apply selected enchant to equipped armor"));
        inv.setItem(14, icon(Material.NETHER_STAR, "Enchantment Presets", "OP Sword, God Armor, God Pickaxe"));
        inv.setItem(16, icon(Material.NAME_TAG, "Item Customizer", "Set display name and lore"));
        inv.setItem(18, icon(Material.WRITABLE_BOOK, "Enchantment Editor", "Upgrade, downgrade or remove enchants"));
        inv.setItem(20, icon(Material.WRITABLE_BOOK, "Enchantment Copy/Paste", "Copy enchants from held item", "Paste onto another held item"));
        inv.setItem(28, icon(Material.SMITHING_TABLE, "Armor Trim Manager", "Patterns + materials"));
        inv.setItem(30, icon(Material.COMPASS, "Search Enchantments", "Search by name in chat"));
        inv.setItem(32, icon(Material.GLOWSTONE_DUST, "Glint Controller", "Toggle visual enchantment glow"));
        inv.setItem(34, icon(Material.BOOK, "Item History", "View recent admin changes"));
        inv.setItem(49, icon(Material.BARRIER, "Close", "Close this menu"));
        p.openInventory(inv);
    }
    private void openEnchant(Player p, String filter) {
        Inventory inv = Bukkit.createInventory(new Menu("enchants"), 54, Component.text(ChatColor.BLACK + "Choose Enchantment"));
        List<Enchantment> list = new ArrayList<>(); Bukkit.getRegistry(Enchantment.class).forEach(list::add);
        list.sort(Comparator.comparing(e -> e.getKey().getKey()));
        List<Enchantment> shown = new ArrayList<>();
        int slot=0;
        for (Enchantment e : list) {
            String n=e.getKey().getKey();
            if (!filter.isBlank() && !n.toLowerCase(Locale.ROOT).contains(filter.toLowerCase(Locale.ROOT))) continue;
            if(slot>=45) break;
            inv.setItem(slot++, icon(Material.ENCHANTED_BOOK, pretty(n), "Click to choose level", "Current max: " + e.getMaxLevel()));
            shown.add(e);
        }
        visibleEnchants.put(p.getUniqueId(), shown);
        inv.setItem(49, icon(Material.ANVIL, "Custom Level", "Enter a level in chat (1-1000)"));
        inv.setItem(53, icon(Material.ARROW, "Back", "Return"));
        p.openInventory(inv);
    }
    private void openLevels(Player p, Enchantment e) {
        selected.put(p.getUniqueId(), e);
        Inventory inv=Bukkit.createInventory(new Menu("levels"), 27, Component.text(ChatColor.BLACK+"Level » "+pretty(e.getKey().getKey())));
        for(int i=1;i<=10;i++) inv.setItem(i-1, icon(Material.EXPERIENCE_BOTTLE, "Level "+roman(i), "Apply to held item"));
        inv.setItem(13, icon(Material.NAME_TAG,"Custom Level","Enter 1-1000 in chat"));
        inv.setItem(22, icon(Material.ARROW,"Back","Return to enchantments"));
        p.openInventory(inv);
    }
    private void openTrimPatterns(Player p) {
        if (!(p.getInventory().getItemInMainHand().getItemMeta() instanceof ArmorMeta)) { p.sendMessage(prefix+ChatColor.RED+"Held item armor nahi hai."); return; }
        Inventory inv=Bukkit.createInventory(new Menu("patterns"),54,Component.text(ChatColor.BLACK+"Choose Trim Pattern"));
        List<TrimPattern> patterns=new ArrayList<>(); Bukkit.getRegistry(TrimPattern.class).forEach(patterns::add);
        patterns.sort(Comparator.comparing(t->t.getKey().getKey())); int i=0;
        for(TrimPattern t:patterns){ if(i>=45)break; inv.setItem(i++,icon(Material.PAPER,pretty(t.getKey().getKey()),"Select pattern")); }
        inv.setItem(53,icon(Material.ARROW,"Back","Return")); p.openInventory(inv);
    }
    private void openTrimMaterials(Player p, TrimPattern pattern) {
        selectedPattern.put(p.getUniqueId(),pattern);
        Inventory inv=Bukkit.createInventory(new Menu("materials"),27,Component.text(ChatColor.BLACK+"Choose Trim Material"));
        List<TrimMaterial> mats=new ArrayList<>(); Bukkit.getRegistry(TrimMaterial.class).forEach(mats::add);
        mats.sort(Comparator.comparing(t->t.getKey().getKey())); int i=0;
        for(TrimMaterial t:mats){ if(i>=18)break; inv.setItem(i++,icon(Material.IRON_INGOT,pretty(t.getKey().getKey()),"Apply trim")); }
        inv.setItem(22,icon(Material.ARROW,"Back","Return to patterns")); p.openInventory(inv);
    }
    private void openEditor(Player p) {
        Inventory inv=Bukkit.createInventory(new Menu("editor"),54,Component.text(ChatColor.BLACK+"Enchantment Editor"));
        ItemStack item=p.getInventory().getItemInMainHand(); int i=0;
        List<Enchantment> shown = new ArrayList<>();
        for(Enchantment e:item.getEnchantments().keySet()){
            if(i>=45)break;
            inv.setItem(i++,icon(Material.ENCHANTED_BOOK,pretty(e.getKey().getKey()),"Current level: "+item.getEnchantmentLevel(e),"Left-click: change level","Right-click: remove"));
            shown.add(e);
        }
        editorEnchants.put(p.getUniqueId(), shown);
        inv.setItem(53,icon(Material.ARROW,"Back","Return")); p.openInventory(inv);
    }
    private void openEnchantCopyMenu(Player p) {
        Inventory inv=Bukkit.createInventory(new Menu("copy"),27,Component.text(ChatColor.BLACK+"Enchantment Copy / Paste"));
        Map<Enchantment,Integer> saved=copiedEnchants.get(p.getUniqueId());
        inv.setItem(10,icon(Material.WRITABLE_BOOK,"Copy Enchantments","Copy all enchants from held item"));
        inv.setItem(13,icon(Material.ENCHANTED_BOOK,"Paste Enchantments","Merge copied enchants onto held item", "Saved: "+(saved==null?0:saved.size())));
        inv.setItem(16,icon(Material.BARRIER,"Clear Clipboard","Delete copied enchantments"));
        inv.setItem(22,icon(Material.ARROW,"Back","Return to main menu"));
        p.openInventory(inv);
    }
    private void openCustomizer(Player p) {
        Inventory inv=Bukkit.createInventory(new Menu("customizer"),27,Component.text(ChatColor.BLACK+"Item Customizer"));
        inv.setItem(10,icon(Material.NAME_TAG,"Set Display Name","Enter name in chat; & color codes supported"));
        inv.setItem(13,icon(Material.WRITABLE_BOOK,"Add Lore Line","Add a lore line in chat"));
        inv.setItem(16,icon(Material.BARRIER,"Clear Lore","Remove all lore lines"));
        inv.setItem(22,icon(Material.ARROW,"Back","Return")); p.openInventory(inv);
    }
    private void openPresets(Player p) {
        Inventory inv=Bukkit.createInventory(new Menu("presets"),27,Component.text(ChatColor.BLACK+"Enchantment Presets"));
        inv.setItem(10,icon(Material.NETHERITE_SWORD,"OP Sword","Sharpness V, Looting III, Unbreaking III, Mending"));
        inv.setItem(13,icon(Material.NETHERITE_CHESTPLATE,"God Armor","Protection IV, Unbreaking III, Mending"));
        inv.setItem(16,icon(Material.NETHERITE_PICKAXE,"God Pickaxe","Efficiency V, Fortune III, Unbreaking III, Mending"));
        inv.setItem(22,icon(Material.ARROW,"Back","Return")); p.openInventory(inv);
    }
    private void openHistory(Player p) {
        Inventory inv=Bukkit.createInventory(new Menu("history"),27,Component.text(ChatColor.BLACK+"Recent Item History"));
        List<String> entries=history.getOrDefault(p.getUniqueId(),new ArrayList<>());
        int i=0; for(String s:entries){if(i>=18)break; inv.setItem(i++,icon(Material.PAPER,s,"Recent change"));}
        inv.setItem(22,icon(Material.ARROW,"Back","Return")); p.openInventory(inv);
    }
    private void snapshot(Player p, String action) {
        ItemStack old=p.getInventory().getItemInMainHand().clone(); undo.put(p.getUniqueId(),old); armorUndo.remove(p.getUniqueId());
        List<String> h=history.computeIfAbsent(p.getUniqueId(),k->new ArrayList<>());
        h.add(0, LocalDateTime.now().toString().substring(0,19)+" - "+action); if(h.size()>18)h.remove(h.size()-1);
        try { Files.createDirectories(getDataFolder().toPath()); Files.writeString(getDataFolder().toPath().resolve("history.log"),p.getName()+" | "+action+System.lineSeparator(),StandardOpenOption.CREATE,StandardOpenOption.APPEND); } catch(IOException ex){getLogger().log(Level.WARNING,"History log failed",ex);}
    }
    private void snapshotArmor(Player p, String action) {
        ItemStack[] old=p.getInventory().getArmorContents();
        armorUndo.put(p.getUniqueId(),Arrays.stream(old).map(it -> it==null?null:it.clone()).toArray(ItemStack[]::new));
        undo.remove(p.getUniqueId());
        List<String> h=history.computeIfAbsent(p.getUniqueId(),k->new ArrayList<>());
        h.add(0,LocalDateTime.now().toString().substring(0,19)+" - "+action); if(h.size()>18)h.remove(h.size()-1);
    }
    private void doUndo(Player p) {
        ItemStack[] oldArmor=armorUndo.remove(p.getUniqueId());
        if(oldArmor!=null){p.getInventory().setArmorContents(oldArmor);p.sendMessage(prefix+ChatColor.GREEN+"Armor set change reverted.");return;}
        ItemStack old=undo.remove(p.getUniqueId());
        if(old==null){p.sendMessage(prefix+ChatColor.RED+"Undo history available nahi.");return;}
        p.getInventory().setItemInMainHand(old); p.sendMessage(prefix+ChatColor.GREEN+"Last held-item change reverted.");
    }
    private void applyEnchant(Player p, Enchantment e, int level) {
        ItemStack item=p.getInventory().getItemInMainHand();
        int safeLevel=Math.max(1,Math.min(1000,level));
        if(armorMode.remove(p.getUniqueId())) {
            snapshotArmor(p,"Full armor enchant "+e.getKey().getKey()+" "+safeLevel);
            ItemStack[] armor=p.getInventory().getArmorContents();
            for(ItemStack piece:armor) if(piece!=null&&!piece.getType().isAir()) piece.addUnsafeEnchantment(e,safeLevel);
            p.getInventory().setArmorContents(armor);
            p.sendMessage(prefix+ChatColor.GREEN+pretty(e.getKey().getKey())+" "+safeLevel+" full armor par apply.");
        } else {
            if(item.getType().isAir())return;
            snapshot(p,"Enchant "+e.getKey().getKey()+" "+safeLevel);
            item.addUnsafeEnchantment(e,safeLevel);
            p.getInventory().setItemInMainHand(item);
            p.sendMessage(prefix+ChatColor.GREEN+pretty(e.getKey().getKey())+" "+safeLevel+" applied.");
        }
        p.playSound(p.getLocation(),Sound.BLOCK_ENCHANTMENT_TABLE_USE,1f,1.2f);
    }
    private void applyPreset(Player p, String type) {
        ItemStack item=p.getInventory().getItemInMainHand(); if(item.getType().isAir())return;
        snapshot(p,"Preset "+type);
        if(type.equals("sword")) add(item,"sharpness",5,"looting",3,"unbreaking",3,"mending",1);
        if(type.equals("armor")) add(item,"protection",4,"unbreaking",3,"mending",1);
        if(type.equals("pickaxe")) add(item,"efficiency",5,"fortune",3,"unbreaking",3,"mending",1);
        p.getInventory().setItemInMainHand(item); p.sendMessage(prefix+ChatColor.GREEN+"Preset applied.");
    }
    private void add(ItemStack item,Object... pairs) {
        for(int i=0;i<pairs.length;i+=2){
            String key=(String)pairs[i]; int lvl=(int)pairs[i+1];
            Enchantment e=Enchantment.getByKey(NamespacedKey.minecraft(key)); if(e!=null)item.addUnsafeEnchantment(e,lvl);
        }
    }
    private String pretty(String s){String[] a=s.replace('_',' ').split(" ");StringJoiner j=new StringJoiner(" ");for(String x:a)j.add(x.substring(0,1).toUpperCase(Locale.ROOT)+x.substring(1));return j.toString();}
    private String roman(int n){return switch(n){case 1->"I";case 2->"II";case 3->"III";case 4->"IV";case 5->"V";case 6->"VI";case 7->"VII";case 8->"VIII";case 9->"IX";default->"X";};}

    @EventHandler public void onClick(InventoryClickEvent e) {
        if(!(e.getWhoClicked() instanceof Player p) || !(e.getView().getTopInventory().getHolder() instanceof Menu menu))return;
        e.setCancelled(true); int slot=e.getRawSlot(); if(slot<0||slot>=e.getView().getTopInventory().getSize())return;
        ItemStack clicked=e.getCurrentItem(); if(clicked==null||clicked.getType().isAir())return;
        String name=ChatColor.stripColor(Objects.toString(clicked.getItemMeta().getDisplayName(),""));
        switch(menu.page){
            case "main" -> {
                switch(slot){
                    case 10 -> openEnchant(p,"");
                    case 12 -> {armorMode.add(p.getUniqueId());openEnchant(p,"");p.sendMessage(prefix+"Select enchantment and level for full armor.");}
                    case 14 -> openPresets(p);
                    case 16 -> openCustomizer(p);
                    case 18 -> openEditor(p);\n                    case 20 -> openEnchantCopyMenu(p);
                    case 28 -> openTrimPatterns(p);
                    case 30 -> {chatMode.put(p.getUniqueId(),"search");p.closeInventory();p.sendMessage(prefix+"Enchantment search term chat mein likho.");}
                    case 32 -> {ItemStack it=p.getInventory().getItemInMainHand();snapshot(p,"Toggle glint");ItemMeta m=it.getItemMeta();m.setEnchantmentGlintOverride(!Boolean.TRUE.equals(m.getEnchantmentGlintOverride()));it.setItemMeta(m);p.sendMessage(prefix+"Glint: "+m.getEnchantmentGlintOverride());}
                    case 34 -> openHistory(p);
                    case 49 -> p.closeInventory();
                }
            }
            case "enchants" -> {
                if(slot==53){openMain(p);return;}
                if(slot==49){chatMode.put(p.getUniqueId(),"level");p.closeInventory();p.sendMessage(prefix+"Custom level 1-1000 likho.");return;}
                List<Enchantment> list=visibleEnchants.getOrDefault(p.getUniqueId(),List.of());
                if(slot<list.size())openLevels(p,list.get(slot));
            }
            case "levels" -> {
                if(slot==22){openEnchant(p,"");return;}
                Enchantment en=selected.get(p.getUniqueId());if(en==null)return;
                if(slot==13){chatMode.put(p.getUniqueId(),"level");p.closeInventory();p.sendMessage(prefix+"Custom level 1-1000 likho.");return;}
                if(slot<10){applyEnchant(p,en,slot+1);if(editorMode.remove(p.getUniqueId())){openEditor(p);return;}}
                p.closeInventory();
            }
            case "patterns" -> {
                if(slot==53){openMain(p);return;}
                List<TrimPattern> patterns=new ArrayList<>();Bukkit.getRegistry(TrimPattern.class).forEach(patterns::add);patterns.sort(Comparator.comparing(a->a.getKey().getKey()));
                if(slot<patterns.size())openTrimMaterials(p,patterns.get(slot));
            }
            case "materials" -> {
                if(slot==22){openTrimPatterns(p);return;}
                List<TrimMaterial> mats=new ArrayList<>();Bukkit.getRegistry(TrimMaterial.class).forEach(mats::add);mats.sort(Comparator.comparing(a->a.getKey().getKey()));
                if(slot<mats.size()){
                    ItemStack it=p.getInventory().getItemInMainHand();
                    if(it.getItemMeta() instanceof ArmorMeta meta){snapshot(p,"Armor trim");meta.setTrim(new ArmorTrim(mats.get(slot),selectedPattern.get(p.getUniqueId())));it.setItemMeta(meta);p.sendMessage(prefix+ChatColor.GREEN+"Trim applied.");}
                    p.closeInventory();
                }
            }
            case "presets" -> {if(slot==10)applyPreset(p,"sword");if(slot==13)applyPreset(p,"armor");if(slot==16)applyPreset(p,"pickaxe");if(slot==22)openMain(p);}
            case "editor" -> {
                if(slot==53){openMain(p);return;}
                List<Enchantment> es=editorEnchants.getOrDefault(p.getUniqueId(),List.of());
                if(slot<es.size()){Enchantment en=es.get(slot);if(e.isRightClick()){snapshot(p,"Remove enchant "+en.getKey());ItemStack it=p.getInventory().getItemInMainHand();it.removeEnchantment(en);p.getInventory().setItemInMainHand(it);p.sendMessage(prefix+"Removed "+pretty(en.getKey().getKey()));openEditor(p);}else{editorMode.add(p.getUniqueId());openLevels(p,en);}}
            }
            case "copy" -> {
                if(slot==10) {
                    ItemStack source=p.getInventory().getItemInMainHand();
                    if(source.getType().isAir()){p.sendMessage(prefix+ChatColor.RED+"Pehle enchanted item pakdo.");return;}
                    Map<Enchantment,Integer> enchants=new HashMap<>(source.getEnchantments());
                    if(enchants.isEmpty()){p.sendMessage(prefix+ChatColor.RED+"Is item par koi enchantment nahi hai.");return;}
                    copiedEnchants.put(p.getUniqueId(),enchants);
                    p.sendMessage(prefix+ChatColor.GREEN+enchants.size()+" enchantment(s) clipboard mein copy ho gaye.");
                    openEnchantCopyMenu(p);
                }
                if(slot==13) {
                    ItemStack target=p.getInventory().getItemInMainHand();
                    Map<Enchantment,Integer> saved=copiedEnchants.get(p.getUniqueId());
                    if(target.getType().isAir()){p.sendMessage(prefix+ChatColor.RED+"Pehle target item pakdo.");return;}
                    if(saved==null||saved.isEmpty()){p.sendMessage(prefix+ChatColor.RED+"Clipboard empty hai. Pehle copy karo.");return;}
                    snapshot(p,"Paste "+saved.size()+" copied enchantments");
                    for(Map.Entry<Enchantment,Integer> entry:saved.entrySet())target.addUnsafeEnchantment(entry.getKey(),entry.getValue());
                    p.getInventory().setItemInMainHand(target);
                    p.sendMessage(prefix+ChatColor.GREEN+saved.size()+" enchantment(s) target item par paste ho gaye.");
                    p.playSound(p.getLocation(),Sound.BLOCK_ENCHANTMENT_TABLE_USE,1f,1.2f);
                    openEnchantCopyMenu(p);
                }
                if(slot==16){copiedEnchants.remove(p.getUniqueId());p.sendMessage(prefix+"Clipboard cleared.");openEnchantCopyMenu(p);}
                if(slot==22)openMain(p);
            }
            case "customizer" -> {
                if(slot==10){chatMode.put(p.getUniqueId(),"name");p.closeInventory();p.sendMessage(prefix+"Item name chat mein likho.");}
                if(slot==13){chatMode.put(p.getUniqueId(),"lore");p.closeInventory();p.sendMessage(prefix+"Lore line chat mein likho.");}
                if(slot==16){ItemStack it=p.getInventory().getItemInMainHand();if(!it.getType().isAir()){snapshot(p,"Clear item lore");ItemMeta m=it.getItemMeta();m.lore(null);it.setItemMeta(m);p.sendMessage(prefix+"Lore cleared.");}openCustomizer(p);}
                if(slot==22)openMain(p);
            }
            case "history" -> {if(slot==22)openMain(p);}
        }
    }
    @EventHandler public void onChat(AsyncPlayerChatEvent e) {
        Player p=e.getPlayer();String mode=chatMode.remove(p.getUniqueId());if(mode==null)return;e.setCancelled(true);
        String msg=e.getMessage().trim();if(msg.equalsIgnoreCase("cancel")){p.sendMessage(prefix+"Cancelled.");return;}
        Bukkit.getScheduler().runTask(this,()->{
            if(mode.equals("search")){openEnchant(p,msg);return;}
            if(mode.equals("level")){try{int level=Integer.parseInt(msg);Enchantment en=selected.get(p.getUniqueId());if(en!=null)applyEnchant(p,en,level);else p.sendMessage(prefix+"Pehle enchantment select karo.");}catch(NumberFormatException ex){p.sendMessage(prefix+"Valid number 1-1000 do.");}return;}
            if(mode.equals("name")){ItemStack it=p.getInventory().getItemInMainHand();if(it.getType().isAir())return;snapshot(p,"Rename item");ItemMeta meta=it.getItemMeta();meta.displayName(Component.text(ChatColor.translateAlternateColorCodes('&',msg)));it.setItemMeta(meta);p.sendMessage(prefix+"Item renamed.");}
            if(mode.equals("lore")){ItemStack it=p.getInventory().getItemInMainHand();if(it.getType().isAir())return;snapshot(p,"Add lore line");ItemMeta meta=it.getItemMeta();List<Component> lore=meta.lore()==null?new ArrayList<>():new ArrayList<>(meta.lore());lore.add(Component.text(ChatColor.translateAlternateColorCodes('&',msg)));meta.lore(lore);it.setItemMeta(meta);p.sendMessage(prefix+"Lore line added.");}
        });
    }
    private record Menu(String page) implements InventoryHolder { public Inventory getInventory(){return null;} }
}

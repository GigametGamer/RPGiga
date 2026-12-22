package io.github.gigametgamer.rpgiga;

import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.boss.*;
import org.bukkit.block.BlockState;
import org.bukkit.command.*;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.*;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.player.*;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.*;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.*;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.*;

public final class RPGiga extends JavaPlugin implements Listener, CommandExecutor, TabCompleter {
    private final Map<UUID, PlayerData> data = new HashMap<>();
    private final Map<UUID, Long> cooldowns = new HashMap<>();
    private final Map<UUID, BossBar> bossBars = new HashMap<>();
    private NamespacedKey bossKey;
    private NamespacedKey relicKey;
    private NamespacedKey eggKey;
    private final Map<String, Location> bossLocations = new HashMap<>();

    private enum ClassType {
        BARDO("Bardo", Material.NOTE_BLOCK, "Harmonia", "Aumenta sua velocidade e concede regeneracao aos aliados proximos."),
        CAVALEIRO("Cavaleiro", Material.IRON_CHESTPLATE, "Postura Guardiã", "Recebe resistencia temporaria e fortalece a defesa."),
        ASSASSINO("Assassino", Material.IRON_SWORD, "Passos Sombrios", "Recebe velocidade e invisibilidade por pouco tempo."),
        MAGO("Mago", Material.BLAZE_ROD, "Chama Arcana", "Dispara uma esfera magica de fogo."),
        CURANDEIRO("Curandeiro", Material.GOLDEN_APPLE, "Pulso Vital", "Recupera sua vida e cura aliados proximos.");

        final String display;
        final Material icon;
        final String skill;
        final String description;
        ClassType(String display, Material icon, String skill, String description) {
            this.display=display; this.icon=icon; this.skill=skill; this.description=description;
        }
        static ClassType parse(String s) {
            for (ClassType c : values()) if (c.name().equalsIgnoreCase(s) || c.display.equalsIgnoreCase(s)) return c;
            return null;
        }
    }

    private enum BossType {
        DRAGAO("dragao","Dragão Ancião", EntityType.BLAZE, Material.DRAGON_BREATH, "Coração Dracônico", ClassType.MAGO),
        CICLOPE("ciclope","Ciclope", EntityType.RAVAGER, Material.ENDER_EYE, "Olho do Ciclope", ClassType.CAVALEIRO),
        PIRATA("pirata","Capitão Pirata", EntityType.PILLAGER, Material.TRIPWIRE_HOOK, "Gancho do Capitão", ClassType.ASSASSINO),
        DEMONIO("demonio","Demônio Mental", EntityType.VINDICATOR, Material.GHAST_TEAR, "Chifre do Demônio", ClassType.BARDO),
        FEITICEIRO("feiticeiro","Feiticeiro Antigo", EntityType.EVOKER, Material.AMETHYST_SHARD, "Runa Ancestral", ClassType.CURANDEIRO);
        final String id, title, relicName;
        final EntityType entity;
        final Material relic;
        final ClassType target;
        BossType(String id,String title,EntityType entity,Material relic,String relicName,ClassType target) {
            this.id=id; this.title=title; this.entity=entity; this.relic=relic; this.relicName=relicName; this.target=target;
        }
        static BossType parse(String id) {
            for (BossType b:values()) if (b.id.equalsIgnoreCase(id)) return b;
            return null;
        }
    }

    private static final class PlayerData {
        ClassType type;
        int level=1, xp=0, mana=100;
        boolean evolved=false;
    }

    @Override public void onEnable() {
        bossKey=new NamespacedKey(this,"boss_id");
        relicKey=new NamespacedKey(this,"relic_id");
        eggKey=new NamespacedKey(this,"boss_egg");
        registerBossEggRecipes();
        loadData();
        Objects.requireNonNull(getCommand("rpg")).setExecutor(this);
        Objects.requireNonNull(getCommand("rpg")).setTabCompleter(this);
        getServer().getPluginManager().registerEvents(this,this);
        new BukkitRunnable() {
            @Override public void run() {
                for (Player p : Bukkit.getOnlinePlayers()) {
                    PlayerData d=getData(p);
                    d.mana=Math.min(100+(d.level-1)*2,d.mana+2);
                    applyPassive(p,d);
                }
                saveData();
            }
        }.runTaskTimer(this,20L,40L);
        getLogger().info("RPGiga habilitado.");
    }

    @Override public void onDisable() { saveData(); }

    private PlayerData getData(Player p) { return data.computeIfAbsent(p.getUniqueId(), id -> new PlayerData()); }
    private void loadData() {
        var cfg=getConfig();
        if (!new java.io.File(getDataFolder(),"players.yml").exists()) return;
        var file=new org.bukkit.configuration.file.YamlConfiguration();
        try { file.load(new java.io.File(getDataFolder(),"players.yml")); }
        catch (Exception ex) { getLogger().warning("Nao foi possivel carregar players.yml: "+ex.getMessage()); return; }
        for (String id:file.getKeys(false)) {
            try {
                PlayerData d=new PlayerData();
                d.type=ClassType.parse(file.getString(id+".class",""));
                d.level=file.getInt(id+".level",1);
                d.xp=file.getInt(id+".xp",0);
                d.mana=file.getInt(id+".mana",100);
                d.evolved=file.getBoolean(id+".evolved",false);
                data.put(UUID.fromString(id),d);
            } catch (Exception ignored) {}
        }
    }
    private void saveData() {
        if (!getDataFolder().exists()) getDataFolder().mkdirs();
        var file=new org.bukkit.configuration.file.YamlConfiguration();
        for (var entry:data.entrySet()) {
            String path=entry.getKey().toString(); PlayerData d=entry.getValue();
            if(d.type!=null) file.set(path+".class",d.type.name());
            file.set(path+".level",d.level); file.set(path+".xp",d.xp);
            file.set(path+".mana",d.mana); file.set(path+".evolved",d.evolved);
        }
        try { file.save(new java.io.File(getDataFolder(),"players.yml")); }
        catch(Exception ex) { getLogger().severe("Falha ao salvar jogadores: "+ex.getMessage()); }
    }

    @Override public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player p)) {
            if(args.length==3 && args[0].equalsIgnoreCase("boss") && args[1].equalsIgnoreCase("summon")) {
                BossType b=BossType.parse(args[2]); if(b==null){sender.sendMessage("Chefe invalido.");return true;}
                spawnBoss(Bukkit.getWorlds().get(0).getSpawnLocation(),b); sender.sendMessage("Chefe invocado."); return true;
            }
            sender.sendMessage("Use este comando dentro do jogo."); return true;
        }
        if(args.length==0){if(getData(p).type==null) openClassMenu(p); else openMenu(p);return true;}
        switch(args[0].toLowerCase(Locale.ROOT)) {
            case "classe" -> { if(getData(p).type!=null) p.sendMessage("§cSua classe já foi escolhida e não pode ser trocada."); else openClassMenu(p); }
            case "status" -> showStatus(p);
            case "habilidade" -> useSkill(p);
            case "evoluir" -> evolve(p);
            case "boss" -> bossCommand(p,args);
            default -> openMenu(p);
        }
        return true;
    }

    private void registerBossEggRecipes() {
        addBossEggRecipe(BossType.DRAGAO, new String[]{" B ","DND"," G "}, Map.of('B',Material.BLAZE_POWDER,'D',Material.DRAGON_BREATH,'N',Material.NETHER_STAR,'G',Material.GHAST_TEAR));
        addBossEggRecipe(BossType.CICLOPE, new String[]{" I ","EOD"," I "}, Map.of('I',Material.IRON_BLOCK,'E',Material.ENDER_EYE,'O',Material.OBSIDIAN,'D',Material.DIAMOND));
        addBossEggRecipe(BossType.PIRATA, new String[]{" G ","CTC"," G "}, Map.of('G',Material.GOLD_INGOT,'C',Material.CROSSBOW,'T',Material.TRIPWIRE_HOOK));
        addBossEggRecipe(BossType.DEMONIO, new String[]{" S ","GNG"," S "}, Map.of('S',Material.SOUL_SAND,'G',Material.GHAST_TEAR,'N',Material.NETHERITE_SCRAP));
        addBossEggRecipe(BossType.FEITICEIRO, new String[]{" A ","ELE"," T "}, Map.of('A',Material.AMETHYST_SHARD,'E',Material.ENCHANTED_BOOK,'L',Material.LAPIS_LAZULI,'T',Material.TOTEM_OF_UNDYING));
    }

    private void addBossEggRecipe(BossType boss, String[] shape, Map<Character,Material> ingredients) {
        NamespacedKey key=new NamespacedKey(this,"ovo_"+boss.id);
        Bukkit.removeRecipe(key);
        ShapedRecipe recipe=new ShapedRecipe(key,createBossEgg(boss));
        recipe.shape(shape);
        for(var entry:ingredients.entrySet()) recipe.setIngredient(entry.getKey(),entry.getValue());
        Bukkit.addRecipe(recipe);
    }

    private Material bossEggMaterial(BossType boss) {
        return switch(boss) {
            case DRAGAO -> Material.BLAZE_SPAWN_EGG;
            case CICLOPE -> Material.RAVAGER_SPAWN_EGG;
            case PIRATA -> Material.PILLAGER_SPAWN_EGG;
            case DEMONIO -> Material.VINDICATOR_SPAWN_EGG;
            case FEITICEIRO -> Material.EVOKER_SPAWN_EGG;
        };
    }

    private ItemStack createBossEgg(BossType boss) {
        ItemStack egg=new ItemStack(bossEggMaterial(boss));
        ItemMeta meta=egg.getItemMeta();
        meta.setDisplayName("§d§l✦ Ovo: "+boss.title+" ✦");
        meta.setLore(List.of("§8━━━━━━━━━━━━━━━━━━","§7Um selo arcano que aprisiona", "§7a essência de um chefe lendário."," ","§eClique com o botão direito", "§epara invocar este chefe.","§cAtenção: o ovo será consumido!","§8━━━━━━━━━━━━━━━━━━"));
        meta.getPersistentDataContainer().set(eggKey,PersistentDataType.STRING,boss.id);
        meta.setItemModel(new NamespacedKey(this,"egg/"+boss.id));
        meta.addEnchant(Enchantment.UNBREAKING,1,true);
        meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
        egg.setItemMeta(meta);
        return egg;
    }

    @EventHandler public void onBossEggUse(PlayerInteractEvent e) {
        if(e.getHand()!=EquipmentSlot.HAND) return;
        if(e.getAction()!=Action.RIGHT_CLICK_AIR && e.getAction()!=Action.RIGHT_CLICK_BLOCK) return;
        ItemStack held=e.getItem();
        if(held==null || !held.hasItemMeta()) return;
        String id=held.getItemMeta().getPersistentDataContainer().get(eggKey,PersistentDataType.STRING);
        if(id==null) return;
        BossType boss=BossType.parse(id);
        if(boss==null) return;
        e.setCancelled(true);
        Player p=e.getPlayer();
        try {
            Location spawn=playerBossSpawn(p);
            spawnBoss(spawn,boss);
            if(p.getGameMode()!=GameMode.CREATIVE) {
                held.setAmount(held.getAmount()-1);
                p.getInventory().setItemInMainHand(held.getAmount()>0?held:null);
            }
            p.sendMessage("§d§lRPGiga §7» §fVocê despertou §d§l"+boss.title+"§f!");
            p.playSound(p.getLocation(),Sound.ENTITY_ENDER_DRAGON_GROWL,0.8f,1.2f);
        } catch(Throwable ex) {
            p.sendMessage("§cNão foi possível invocar o chefe: "+ex.getClass().getSimpleName());
            getLogger().severe("Falha ao usar ovo "+boss.id+": "+ex.getMessage());
            ex.printStackTrace();
        }
    }

    private void bossCommand(Player p,String[] args) {
        if(args.length<2){p.sendMessage("§e/rpg boss list | summon <id> | compass <id>");return;}
        if(args[1].equalsIgnoreCase("list")) {
            for(BossType b:BossType.values()) p.sendMessage("§6"+b.id+" §7— "+b.title+" (§f"+b.relicName+"§7)");
        } else if(args[1].equalsIgnoreCase("summon")) {
            if(!p.hasPermission("rpgiga.admin")){p.sendMessage("§cSem permissao.");return;}
            if(args.length<3){p.sendMessage("§cUse /rpg boss summon <id>");return;}
            BossType b=BossType.parse(args[2]); if(b==null){p.sendMessage("§cChefe invalido.");return;}
            try {
                spawnBoss(playerBossSpawn(p),b);
                p.sendMessage("§a[ RPGiga ] §fComando de invocação executado para §e"+b.title+"§f.");
            } catch (Throwable ex) {
                p.sendMessage("§c[ RPGiga ] Falha ao invocar "+b.title+": "+ex.getClass().getSimpleName());
                p.sendMessage("§7Confira o console do servidor para ver o erro completo.");
                getLogger().severe("Falha ao invocar o boss "+b.id+" para "+p.getName()+": "+ex.getMessage());
                ex.printStackTrace();
            }
        } else if(args[1].equalsIgnoreCase("compass")) {
            if(args.length<3){p.sendMessage("§cUse /rpg boss compass <id>");return;}
            BossType b=BossType.parse(args[2]); Location loc=b==null?null:bossLocations.get(b.id);
            if(loc==null || loc.getWorld()==null){p.sendMessage("§cEsse chefe nao tem localizacao ativa.");return;}
            ItemStack compass=new ItemStack(Material.COMPASS); ItemMeta meta=compass.getItemMeta();
            meta.setDisplayName("§eRastreador: "+b.title); meta.setLore(List.of("§7Aponta para o chefe ativo.")); compass.setItemMeta(meta);
            p.getInventory().addItem(compass); p.setCompassTarget(loc); p.sendMessage("§aBussola individual recebida.");
        }
    }

    private static final String CLASS_MENU_TITLE="§8✦ §5ESCOLHA SUA CLASSE §8✦";
    private static final String MAIN_MENU_TITLE="§8✦ §5RPGIGA §8✦";
    private static final String BOSS_MENU_TITLE="§8✦ §4BESTIÁRIO RPGIGA §8✦";
    private void openMenu(Player p) {
        PlayerData d=getData(p);
        if(d.type==null){openClassMenu(p);return;}
        Inventory inv=Bukkit.createInventory(null,45,MAIN_MENU_TITLE);
        fillFrame(inv, Material.PURPLE_STAINED_GLASS_PANE);
        inv.setItem(13,glowItem(Material.NETHER_STAR,"§d§lRPGiga",List.of("§7Sua jornada está em andamento.","§7Classe: §f"+d.type.display,"§7Nível: §f"+d.level)));
        inv.setItem(20,item(Material.PLAYER_HEAD,"§b§lMeu status",List.of("§7Veja seus atributos, nível e mana.","§eClique para abrir.")));
        inv.setItem(22,item(Material.BLAZE_POWDER,"§c§lHabilidade",List.of("§7"+d.type.skill,"§7Custo: §b"+(d.evolved?20:30)+" de mana","§eClique para usar.")));
        inv.setItem(24,item(Material.NETHER_STAR,"§d§lEvoluir classe",List.of("§7Derrote o chefe da sua classe.","§7e use a relíquia para evoluir.","§eClique para verificar.")));
        inv.setItem(31,item(Material.BOOK,"§e§lSua classe",List.of("§f"+d.type.display,"§7Sua escolha é permanente.")));
        inv.setItem(40,glowItem(Material.DRAGON_HEAD,"§4§lBestiário",List.of("§7Conheça os cinco chefes lendários.","§7Veja suas relíquias e classes vinculadas.","§eClique para abrir.")));
        p.openInventory(inv);
    }
    private void openBossMenu(Player p) {
        Inventory inv=Bukkit.createInventory(null,27,BOSS_MENU_TITLE);
        fillFrame(inv,Material.BLACK_STAINED_GLASS_PANE);
        Material[] icons={Material.BLAZE_SPAWN_EGG,Material.RAVAGER_SPAWN_EGG,Material.PILLAGER_SPAWN_EGG,Material.VINDICATOR_SPAWN_EGG,Material.EVOKER_SPAWN_EGG};
        int[] slots={10,12,14,16,22};
        int i=0;
        for(BossType b:BossType.values()) {
            inv.setItem(slots[i],glowItem(icons[i],"§c§l"+b.title,List.of("§8━━━━━━━━━━━━━━━━━━","§7Relíquia: §d"+b.relicName,"§7Classe vinculada: §f"+b.target.display,"§eRastreador: /rpg boss compass "+b.id)));
            i++;
        }
        inv.setItem(4,item(Material.NETHER_STAR,"§d§lBestiário RPGiga",List.of("§7Cinco criaturas lendárias.","§7Cada uma guarda uma relíquia única.")));
        p.openInventory(inv);
    }

    private void openClassMenu(Player p) {
        PlayerData d=getData(p);
        if(d.type!=null){p.sendMessage("§cSua classe já está definida: §e"+d.type.display+"§c. A escolha é permanente.");return;}
        Inventory inv=Bukkit.createInventory(null,54,CLASS_MENU_TITLE);
        fillFrame(inv,Material.BLACK_STAINED_GLASS_PANE);
        inv.setItem(4,glowItem(Material.NETHER_STAR,"§d§lESCOLHA SEU DESTINO",List.of("§7Esta decisão define seu estilo de jogo.","§cAtenção: não será possível trocar depois!")));
        int[] slots={20,22,24,30,32};
        int i=0;
        for(ClassType c:ClassType.values()){
            List<String> lore=new ArrayList<>();
            lore.add("§8━━━━━━━━━━━━━━━━");
            lore.add("§7Habilidade: §f"+c.skill);
            lore.add("§7"+c.description);
            lore.add(" ");
            lore.add("§eClique para escolher esta classe");
            inv.setItem(slots[i++],glowItem(c.icon,"§6§l"+c.display,lore));
        }
        inv.setItem(49,item(Material.BARRIER,"§cEscolha permanente",List.of("§7Pense bem antes de selecionar.","§7Você não poderá trocar de classe.")));
        p.openInventory(inv);
    }
    private void fillFrame(Inventory inv,Material material){
        ItemStack pane=item(material," ",List.of());
        for(int slot=0;slot<inv.getSize();slot++){
            int row=slot/9,col=slot%9;
            if(row==0||row==inv.getSize()/9-1||col==0||col==8) inv.setItem(slot,pane);
        }
    }
    private ItemStack glowItem(Material mat,String name,List<String> lore){
        ItemStack stack=item(mat,name,lore);
        ItemMeta meta=stack.getItemMeta();
        meta.addEnchant(Enchantment.UNBREAKING,1,true);
        meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
        stack.setItemMeta(meta);
        return stack;
    }
    private ItemStack item(Material mat,String name,List<String> lore) {
        ItemStack stack=new ItemStack(mat); ItemMeta meta=stack.getItemMeta();
        meta.setDisplayName(name); meta.setLore(lore); stack.setItemMeta(meta); return stack;
    }

    @EventHandler public void onMenuClick(InventoryClickEvent e) {
        if(!(e.getWhoClicked() instanceof Player p)) return;
        String title=e.getView().getTitle();
        if(!title.equals(MAIN_MENU_TITLE) && !title.equals(CLASS_MENU_TITLE) && !title.equals(BOSS_MENU_TITLE)) return;
        e.setCancelled(true);
        if(e.getCurrentItem()==null || !e.getCurrentItem().hasItemMeta()) return;
        String name=ChatColor.stripColor(e.getCurrentItem().getItemMeta().getDisplayName());
        if(title.equals(BOSS_MENU_TITLE)) { p.closeInventory(); p.sendMessage("§6§lRPGiga §7» §fUse /rpg boss list para consultar os chefes e /rpg boss compass <id> para rastrear um chefe ativo."); return; }
        if(title.equals(MAIN_MENU_TITLE)) {
            switch(name) {
                case "Sua classe" -> p.sendMessage("§eSua classe é permanente: §f"+getData(p).type.display);
                case "Meu status" -> showStatus(p);
                case "Habilidade" -> {p.closeInventory();useSkill(p);}
                case "Evoluir classe" -> {p.closeInventory();evolve(p);}
                case "Bestiário" -> openBossMenu(p);
            }
        } else {
            ClassType chosen=ClassType.parse(name);
            if(chosen!=null) {
                PlayerData d=getData(p);
                if(d.type!=null){p.closeInventory();p.sendMessage("§cSua classe já foi definida e não pode ser trocada.");return;}
                d.type=chosen; d.level=1; d.xp=0; d.evolved=false; d.mana=100;
                p.closeInventory();
                p.sendMessage("§6§lRPGiga §aVocê escolheu §e§l"+chosen.display+"§a! Sua jornada começou.");
                applyPassive(p,d); saveData(); openMenu(p);
            }
        }
    }

    private void showStatus(Player p) {
        PlayerData d=getData(p);
        p.sendMessage("§6§lRPGiga §7— §f"+(d.type==null?"Sem classe":d.type.display));
        p.sendMessage("§eNivel: §f"+d.level+" §7| §eXP: §f"+d.xp+"/"+xpNeeded(d.level));
        p.sendMessage("§bMana: §f"+d.mana+"/"+(100+(d.level-1)*2)+" §7| §dEvoluido: "+(d.evolved?"§asim":"§cnao"));
        p.sendMessage("§7Forca: §f"+(d.type==null?0:baseDamage(d))+" §7| Defesa: §f"+(d.type==null?0:defense(d)));
    }
    private int xpNeeded(int level){return 100+level*50;}
    private int baseDamage(PlayerData d){return 2+d.level/3+(d.evolved?3:0);}
    private int defense(PlayerData d){return (d.type==ClassType.CAVALEIRO?3:1)+(d.evolved?2:0);}

    private void applyPassive(Player p,PlayerData d) {
        if(d.type==null) return;
        if(d.type==ClassType.BARDO) p.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION,60,0,true,false));
        if(d.type==ClassType.CAVALEIRO) p.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE,60,d.evolved?1:0,true,false));
        if(d.type==ClassType.ASSASSINO) p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED,60,d.evolved?1:0,true,false));
        if(d.type==ClassType.MAGO) p.addPotionEffect(new PotionEffect(PotionEffectType.FIRE_RESISTANCE,60,0,true,false));
        if(d.type==ClassType.CURANDEIRO) p.addPotionEffect(new PotionEffect(PotionEffectType.WATER_BREATHING,60,d.evolved?1:0,true,false));
    }

    private void useSkill(Player p) {
        PlayerData d=getData(p);
        if(d.type==null){p.sendMessage("§cEscolha uma classe primeiro: /rpg classe");return;}
        long now=System.currentTimeMillis(), ready=cooldowns.getOrDefault(p.getUniqueId(),0L);
        if(now<ready){p.sendMessage("§cA habilidade recarrega em "+((ready-now+999)/1000)+"s.");return;}
        int cost=d.evolved?20:30;
        if(d.mana<cost){p.sendMessage("§cMana insuficiente. Aguarde a regeneracao.");return;}
        d.mana-=cost; cooldowns.put(p.getUniqueId(),now-(0)+ (d.evolved?12000:18000));
        switch(d.type) {
            case BARDO -> {
                for(Entity ent:p.getNearbyEntities(8,5,8)) if(ent instanceof Player ally) ally.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION,160,d.evolved?1:0));
                p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED,200,1));
                p.sendMessage("§dSua harmonia fortalece o grupo!");
            }
            case CAVALEIRO -> {
                p.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE,200,d.evolved?2:1));
                p.addPotionEffect(new PotionEffect(PotionEffectType.ABSORPTION,200,1));
                p.sendMessage("§6Voce assume uma postura guardia!");
            }
            case ASSASSINO -> {
                p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED,180,d.evolved?2:1));
                p.addPotionEffect(new PotionEffect(PotionEffectType.INVISIBILITY,100,0));
                p.sendMessage("§8Seus passos ficam quase imperceptiveis.");
            }
            case MAGO -> {
                Fireball fire=p.launchProjectile(Fireball.class); fire.setIsIncendiary(false); fire.setYield(0);
                p.sendMessage("§cVoce conjura uma chama arcana!");
            }
            case CURANDEIRO -> {
                for(Entity ent:p.getNearbyEntities(8,5,8)) if(ent instanceof Player ally) ally.setHealth(Math.min(ally.getMaxHealth(),ally.getHealth()+6));
                p.setHealth(Math.min(p.getMaxHealth(),p.getHealth()+(d.evolved?12:8)));
                p.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION,120,1));
                p.sendMessage("§aO pulso vital restaura sua equipe!");
            }
        }
        saveData();
    }

    @EventHandler public void onDamage(EntityDamageByEntityEvent e) {
        if(e.getEntity() instanceof Player victim) {
            PlayerData d=getData(victim);
            if(d.type!=null) e.setDamage(Math.max(0,e.getDamage()*(d.type==ClassType.CAVALEIRO?0.72:0.92)-(d.evolved?1:0)));
        }
        if(e.getDamager() instanceof Player attacker) {
            PlayerData d=getData(attacker);
            if(d.type!=null) e.setDamage(e.getDamage()+baseDamage(d)*0.35);
        }
    }

    @EventHandler public void onKill(EntityDeathEvent e) {
        LivingEntity dead=e.getEntity();
        String bossId=dead.getPersistentDataContainer().get(bossKey,PersistentDataType.STRING);
        if(bossId!=null) {
            BossType b=BossType.parse(bossId);
            if(b!=null) {
                dead.getWorld().dropItemNaturally(dead.getLocation(),createRelic(b));
                for(Player p:dead.getWorld().getPlayers()) if(p.getLocation().distanceSquared(dead.getLocation())<2500) giveXp(p,150);
                bossLocations.remove(b.id);
                BossBar bar=bossBars.remove(dead.getUniqueId()); if(bar!=null) bar.removeAll();
                Bukkit.broadcastMessage("§6§lRPGiga §e"+b.title+" foi derrotado! Reliquia especial recebida.");
            }
            return;
        }
        Player killer=dead.getKiller();
        if(killer!=null && !(dead instanceof Player)) giveXp(killer,10);
    }
    private void giveXp(Player p,int amount) {
        PlayerData d=getData(p); if(d.type==null) return;
        d.xp+=amount;
        while(d.xp>=xpNeeded(d.level)) {d.xp-=xpNeeded(d.level);d.level++;d.mana=100+(d.level-1)*2;p.sendMessage("§6§lRPGiga §aNivel aumentado! Agora voce e nivel "+d.level+".");}
        saveData();
    }

    private ItemStack createRelic(BossType b) {
        ItemStack it=new ItemStack(b.relic); ItemMeta meta=it.getItemMeta();
        meta.setDisplayName("§d"+b.relicName);
        meta.setLore(List.of("§7Relíquia de "+b.title,"§7Classe: "+b.target.display,"§eUse /rpg evoluir para evoluir."));
        meta.getPersistentDataContainer().set(relicKey,PersistentDataType.STRING,b.id);
        meta.setItemModel(new NamespacedKey(this,"relic/"+b.id));
        meta.addEnchant(Enchantment.UNBREAKING,1,true); it.setItemMeta(meta); return it;
    }
    private void evolve(Player p) {
        PlayerData d=getData(p);
        if(d.type==null){p.sendMessage("§cEscolha uma classe primeiro.");return;}
        if(d.evolved){p.sendMessage("§aSua classe ja esta evoluida.");return;}
        BossType needed=null; for(BossType b:BossType.values()) if(b.target==d.type) needed=b;
        if(needed==null){return;}
        for(ItemStack it:p.getInventory().getContents()) {
            if(it==null || !it.hasItemMeta()) continue;
            String id=it.getItemMeta().getPersistentDataContainer().get(relicKey,PersistentDataType.STRING);
            if(needed.id.equals(id)) {
                it.setAmount(it.getAmount()-1); d.evolved=true; d.mana=100+(d.level-1)*2;
                p.sendMessage("§d§lEVOLUCAO! §aSua classe "+d.type.display+" foi aprimorada.");
                saveData(); return;
            }
        }
        p.sendMessage("§cVoce precisa da reliquia: §e"+needed.relicName);
    }

    private void bossSpecialAttack(LivingEntity boss,Player target,BossType type) {
        Location center=boss.getLocation();
        World world=center.getWorld();
        switch(type) {
            case DRAGAO -> {
                world.spawnParticle(Particle.DRAGON_BREATH,center.clone().add(0,1,0),85,1.5,1,1.5,0.08);
                world.playSound(center,Sound.ENTITY_BLAZE_SHOOT,1.5f,0.55f);
                for(Entity entity:boss.getNearbyEntities(6,4,6)) if(entity instanceof Player victim) {
                    victim.damage(7,boss); victim.setFireTicks(100);
                    victim.addPotionEffect(new PotionEffect(PotionEffectType.WEAKNESS,50,0));
                }
                for(int i=0;i<2;i++) {
                    Location flame=target.getLocation().clone().add((i==0?2:-2),1,0);
                    world.spawnParticle(Particle.FLAME,flame,35,0.7,0.5,0.7,0.03);
                    target.damage(2,boss);
                }
            }
            case CICLOPE -> {
                world.spawnParticle(Particle.EXPLOSION,center,5,1.5,0.3,1.5,0);
                world.spawnParticle(Particle.BLOCK,center,45,1.8,0.2,1.8,Material.DEEPSLATE.createBlockData());
                world.playSound(center,Sound.ENTITY_RAVAGER_ROAR,1.6f,0.65f);
                for(Entity entity:boss.getNearbyEntities(7,4,7)) if(entity instanceof Player victim) {
                    victim.damage(9,boss);
                    org.bukkit.util.Vector push=victim.getLocation().toVector().subtract(center.toVector());
                    if(push.lengthSquared()>0.01) victim.setVelocity(push.normalize().multiply(1.5).setY(0.8));
                }
            }
            case PIRATA -> {
                world.spawnParticle(Particle.CRIT,center.clone().add(0,1,0),55,1,0.8,1,0.25);
                world.playSound(center,Sound.ENTITY_PILLAGER_CELEBRATE,1.2f,0.7f);
                if(boss instanceof Mob mob) mob.setTarget(target);
                for(int i=0;i<2;i++) {
                    Location add=target.getLocation().clone().add(i==0?2:-2,0,2);
                    world.spawnEntity(add,EntityType.SKELETON);
                }
                target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS,45,0));
            }
            case DEMONIO -> {
                world.spawnParticle(Particle.SOUL,center.clone().add(0,1,0),70,1.2,1,1.2,0.06);
                world.spawnParticle(Particle.REVERSE_PORTAL,center,35,1,1,1,0.1);
                world.playSound(center,Sound.ENTITY_WITHER_AMBIENT,1.1f,0.7f);
                for(Entity entity:boss.getNearbyEntities(7,4,7)) if(entity instanceof Player victim) {
                    victim.addPotionEffect(new PotionEffect(PotionEffectType.DARKNESS,90,0));
                    victim.addPotionEffect(new PotionEffect(PotionEffectType.WEAKNESS,90,1));
                    victim.damage(5,boss);
                }
                if(boss instanceof Mob mob) mob.setTarget(target);
            }
            case FEITICEIRO -> {
                world.spawnParticle(Particle.ENCHANT,center.clone().add(0,1,0),100,1.5,1,1.5,0.8);
                world.spawnParticle(Particle.WITCH,center,35,1,1,1,0.1);
                world.playSound(center,Sound.ENTITY_EVOKER_PREPARE_ATTACK,1.3f,0.65f);
                for(Entity entity:boss.getNearbyEntities(8,5,8)) if(entity instanceof Player victim) {
                    victim.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS,80,1));
                    victim.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING,80,0));
                }
                world.strikeLightningEffect(target.getLocation());
                Location fang=target.getLocation().clone();
                fang.setY(Math.max(world.getMinHeight()+1,fang.getY()));
                world.spawnEntity(fang,EntityType.EVOKER_FANGS);
            }
        }
    }

    private Location playerBossSpawn(Player p){
        Location eye=p.getLocation().clone();
        org.bukkit.util.Vector direction=eye.getDirection().setY(0);
        if(direction.lengthSquared()<0.001) direction=new org.bukkit.util.Vector(0,0,1);
        direction.normalize();
        Location candidate=eye.clone().add(direction.multiply(3));
        World world=candidate.getWorld();
        if(world==null) throw new IllegalStateException("Mundo do jogador não encontrado.");
        candidate.setX(Math.floor(candidate.getX())+0.5);
        candidate.setZ(Math.floor(candidate.getZ())+0.5);
        candidate.setY(Math.max(world.getMinHeight()+2,Math.min(world.getMaxHeight()-3,eye.getY())));
        for(int offset=0;offset<=6;offset++){
            Location test=candidate.clone().add(0,offset,0);
            if(test.getBlock().isPassable() && test.clone().add(0,1,0).getBlock().isPassable()){
                test.setYaw(p.getLocation().getYaw()+180);
                test.setPitch(0);
                return test;
            }
        }
        Location fallback=eye.clone().add(0,1,0);
        fallback.setPitch(0);
        return fallback;
    }
    private void pMessageToNearby(World world,Location loc,String message){
        for(Player viewer:world.getPlayers()) if(viewer.getLocation().distanceSquared(loc)<48*48) viewer.sendMessage(message);
    }

    private void buildBossArena(Location center,BossType boss) {
        World world=center.getWorld();
        if(world==null) return;
        Material accent=switch(boss) {
            case DRAGAO -> Material.MAGMA_BLOCK;
            case CICLOPE -> Material.POLISHED_DEEPSLATE;
            case PIRATA -> Material.DARK_OAK_PLANKS;
            case DEMONIO -> Material.SOUL_SAND;
            case FEITICEIRO -> Material.PURPUR_BLOCK;
        };
        Material trim=switch(boss) {
            case DRAGAO -> Material.BLACKSTONE;
            case CICLOPE -> Material.IRON_BLOCK;
            case PIRATA -> Material.CUT_COPPER;
            case DEMONIO -> Material.CRYING_OBSIDIAN;
            case FEITICEIRO -> Material.AMETHYST_BLOCK;
        };
        int radius=8;
        // Non-destructive decorations: only empty blocks are filled.
        for(int angle=0;angle<360;angle+=10) {
            double radians=Math.toRadians(angle);
            int x=center.getBlockX()+(int)Math.round(Math.cos(radians)*radius);
            int z=center.getBlockZ()+(int)Math.round(Math.sin(radians)*radius);
            for(int y=0;y<2;y++) {
                Location block=new Location(world,x,center.getBlockY()+y,z);
                if(block.getBlock().getType().isAir()) block.getBlock().setType(y==0?accent:trim,false);
            }
        }
        int[][] corners={{-6,-6},{-6,6},{6,-6},{6,6}};
        for(int[] corner:corners) {
            int x=center.getBlockX()+corner[0], z=center.getBlockZ()+corner[1];
            for(int y=0;y<4;y++) {
                Location block=new Location(world,x,center.getBlockY()+y,z);
                if(block.getBlock().getType().isAir()) block.getBlock().setType(y==3?trim:accent,false);
            }
            world.spawnParticle(Particle.END_ROD,new Location(world,x+0.5,center.getY()+4.2,z+0.5),12,0.25,0.3,0.25,0.01);
        }
        world.spawnParticle(Particle.PORTAL,center.clone().add(0,1,0),90,3.5,0.8,3.5,0.08);
        world.playSound(center,Sound.BLOCK_BEACON_ACTIVATE,0.8f,0.7f);
    }

    private void spawnBoss(Location at,BossType b) {
        if(at==null || at.getWorld()==null) throw new IllegalStateException("Local de invocação inválido.");
        World world=at.getWorld();
        Location spawn=at.clone();
        world.getChunkAt(spawn).load();
        buildBossArena(spawn,b);
        Entity spawned=world.spawnEntity(spawn,b.entity);
        if(spawned==null || !spawned.isValid()){
            if(spawned!=null) spawned.remove();
            throw new IllegalStateException("O servidor recusou a criação da entidade "+b.entity+".");
        }
        if(!(spawned instanceof LivingEntity mob)){
            spawned.remove();
            throw new IllegalStateException("A entidade "+b.entity+" não é uma criatura viva.");
        }
        mob.setCustomName("§c§l☠ "+b.title+" ☠"); mob.setCustomNameVisible(true);
        double hp=switch(b){case DRAGAO->260;case CICLOPE->360;case PIRATA->220;case DEMONIO->240;case FEITICEIRO->210;};
        var maxHealth=mob.getAttribute(Attribute.MAX_HEALTH);
        if(maxHealth!=null) maxHealth.setBaseValue(hp);
        mob.setHealth(Math.min(hp,mob.getMaxHealth()));
        mob.getPersistentDataContainer().set(bossKey,PersistentDataType.STRING,b.id);
        mob.setRemoveWhenFarAway(false);
        mob.setGlowing(true);
        mob.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, Integer.MAX_VALUE, 0, true, false));
        if(mob instanceof Mob creature) {
            creature.setAI(true);
            var speed=creature.getAttribute(Attribute.MOVEMENT_SPEED);
            if(speed!=null) speed.setBaseValue(switch(b){case CICLOPE->0.32;case DEMONIO->0.34;case PIRATA->0.30;default->speed.getBaseValue();});
            var attack=creature.getAttribute(Attribute.ATTACK_DAMAGE);
            if(attack!=null) attack.setBaseValue(switch(b){case CICLOPE->18;case DEMONIO->14;case PIRATA->9;case FEITICEIRO->8;default->attack.getBaseValue();});
        }
        EntityEquipment gear=mob.getEquipment();
        if(gear!=null) {
            gear.setHelmet(new ItemStack(switch(b) {
                case DRAGAO -> Material.DRAGON_HEAD;
                case CICLOPE -> Material.IRON_HELMET;
                case PIRATA -> Material.GOLDEN_HELMET;
                case DEMONIO -> Material.WITHER_SKELETON_SKULL;
                case FEITICEIRO -> Material.CARVED_PUMPKIN;
            }));
            gear.setChestplate(new ItemStack(switch(b) {
                case DRAGAO, DEMONIO -> Material.NETHERITE_CHESTPLATE;
                case CICLOPE -> Material.IRON_CHESTPLATE;
                case PIRATA -> Material.CHAINMAIL_CHESTPLATE;
                case FEITICEIRO -> Material.ENCHANTED_BOOK;
            }));
            gear.setLeggings(new ItemStack(switch(b) {
                case DRAGAO, DEMONIO -> Material.NETHERITE_LEGGINGS;
                case CICLOPE -> Material.IRON_LEGGINGS;
                case PIRATA -> Material.LEATHER_LEGGINGS;
                case FEITICEIRO -> Material.CHAINMAIL_LEGGINGS;
            }));
            gear.setBoots(new ItemStack(switch(b) {
                case DRAGAO, DEMONIO -> Material.NETHERITE_BOOTS;
                case CICLOPE -> Material.IRON_BOOTS;
                case PIRATA -> Material.LEATHER_BOOTS;
                case FEITICEIRO -> Material.CHAINMAIL_BOOTS;
            }));
            gear.setItemInMainHand(new ItemStack(switch(b) {
                case DRAGAO -> Material.BLAZE_ROD;
                case CICLOPE -> Material.IRON_AXE;
                case PIRATA -> Material.CROSSBOW;
                case DEMONIO -> Material.NETHERITE_AXE;
                case FEITICEIRO -> Material.ENCHANTED_BOOK;
            }));
            if(b==BossType.PIRATA) gear.setItemInOffHand(new ItemStack(Material.SHIELD));
            gear.setDropChance(EquipmentSlot.HAND,0f);
            gear.setDropChance(EquipmentSlot.OFF_HAND,0f);
            gear.setDropChance(EquipmentSlot.HEAD,0f);
            gear.setDropChance(EquipmentSlot.CHEST,0f);
            gear.setDropChance(EquipmentSlot.LEGS,0f);
            gear.setDropChance(EquipmentSlot.FEET,0f);
        }
        mob.addPotionEffect(new PotionEffect(PotionEffectType.FIRE_RESISTANCE,Integer.MAX_VALUE,0,true,false));
        mob.addPotionEffect(new PotionEffect(PotionEffectType.SPEED,Integer.MAX_VALUE, b==BossType.CICLOPE?0:1,true,false));
        mob.getWorld().spawnParticle(Particle.SOUL_FIRE_FLAME,spawn.clone().add(0,1,0),35,0.8,1,0.8,0.03);
        mob.getWorld().spawnParticle(Particle.TOTEM_OF_UNDYING,spawn.clone().add(0,1,0),20,0.6,0.8,0.6,0.05);
        BossBar bar=Bukkit.createBossBar("§c"+b.title,BarColor.PURPLE,BarStyle.SEGMENTED_10);
        bar.setVisible(true); bossBars.put(mob.getUniqueId(),bar);
        new BukkitRunnable() {
            @Override public void run() {
                if(!mob.isValid() || mob.isDead()){bar.removeAll();bossBars.remove(mob.getUniqueId());cancel();return;}
                bar.setProgress(Math.max(0,Math.min(1,mob.getHealth()/mob.getMaxHealth())));
                Player target=mob.getWorld().getPlayers().stream().filter(pl->pl.getLocation().distanceSquared(mob.getLocation())<24*24).min(Comparator.comparingDouble(pl->pl.getLocation().distanceSquared(mob.getLocation()))).orElse(null);
                if(mob instanceof Mob creature && target!=null) creature.setTarget(target);
                if(target!=null && mob.getTicksLived()%100==0) bossSpecialAttack(mob,target,b);
                for(Player p:mob.getWorld().getPlayers()) {
                    if(p.getLocation().distanceSquared(mob.getLocation())<50*50) bar.addPlayer(p);
                    else bar.removePlayer(p);
                }
            }
        }.runTaskTimer(this,0L,10L);
        bossLocations.put(b.id,spawn.clone());
        for(Player nearby:world.getPlayers()) if(nearby.getLocation().distanceSquared(spawn)<50*50) bar.addPlayer(nearby);
        Bukkit.broadcastMessage("§6§lRPGiga §c☠ "+b.title+" §efoi invocado em §f"+world.getName()+" "+spawn.getBlockX()+", "+spawn.getBlockY()+", "+spawn.getBlockZ()+"§e!");
        pMessageToNearby(world,spawn,"§aBoss criado: §e"+b.title+" §7("+spawn.getBlockX()+", "+spawn.getBlockY()+", "+spawn.getBlockZ()+")");
        getLogger().info("Boss "+b.id+" criado como "+mob.getType()+" UUID="+mob.getUniqueId()+" em "+world.getName()+" "+spawn.getBlockX()+","+spawn.getBlockY()+","+spawn.getBlockZ());
        Bukkit.getScheduler().runTask(this,()->{
            if(!mob.isValid() || mob.isDead()) getLogger().warning("Boss "+b.id+" foi removido logo após a invocação.");
        });
    }


    /*
     * World generation: each newly generated chunk gets a deterministic roll.
     * The structures are kept inside their own chunk and only replace natural
     * terrain in the footprint, never overwrite player-built blocks (because
     * the event only runs for brand-new chunks).
     */
    @EventHandler public void onNewChunk(ChunkLoadEvent event) {
        if (!event.isNewChunk()) return;
        World world=event.getWorld();
        if (world.getEnvironment()!=World.Environment.NORMAL) return;
        int cx=event.getChunk().getX(), cz=event.getChunk().getZ();
        long seed=world.getSeed() ^ ((long)cx*341873128712L) ^ ((long)cz*132897987541L);
        Random random=new Random(seed);
        // About one landmark per 180 newly generated chunks.
        if(random.nextInt(180)!=0) return;
        BossType boss=BossType.values()[random.nextInt(BossType.values().length)];
        Bukkit.getScheduler().runTask(this,()->generateWorldSanctuary(world,cx,cz,boss));
    }

    private void generateWorldSanctuary(World world,int chunkX,int chunkZ,BossType boss) {
        int x=chunkX*16+8, z=chunkZ*16+8;
        int y=world.getHighestBlockYAt(x,z);
        if(y<=world.getMinHeight()+2 || y>=world.getMaxHeight()-12) return;
        Material ground=world.getBlockAt(x,y-1,z).getType();
        if(ground==Material.WATER || ground==Material.LAVA || ground==Material.MAGMA_BLOCK) return;
        // Reject steep or aquatic footprints.
        int min=y,max=y;
        for(int dx=-6;dx<=6;dx+=6) for(int dz=-6;dz<=6;dz+=6) {
            int h=world.getHighestBlockYAt(x+dx,z+dz);
            min=Math.min(min,h); max=Math.max(max,h);
            Material top=world.getBlockAt(x+dx,h-1,z+dz).getType();
            if(top==Material.WATER || top==Material.LAVA) return;
        }
        if(max-min>3) return;
        Location center=new Location(world,x+0.5,y,z+0.5);
        buildGeneratedSanctuary(center,boss);
        getLogger().info("Santuário RPGiga gerado: "+boss.id+" em "+world.getName()+" "+x+","+y+","+z);
    }

    private void buildGeneratedSanctuary(Location center,BossType boss) {
        World w=center.getWorld(); if(w==null) return;
        Material floor,wall,trim,light;
        switch(boss) {
            case DRAGAO -> {floor=Material.BLACKSTONE; wall=Material.POLISHED_BLACKSTONE_BRICKS; trim=Material.MAGMA_BLOCK; light=Material.SHROOMLIGHT;}
            case CICLOPE -> {floor=Material.COBBLED_DEEPSLATE; wall=Material.DEEPSLATE_BRICKS; trim=Material.IRON_BLOCK; light=Material.LANTERN;}
            case PIRATA -> {floor=Material.SPRUCE_PLANKS; wall=Material.DARK_OAK_PLANKS; trim=Material.CUT_COPPER; light=Material.SOUL_LANTERN;}
            case DEMONIO -> {floor=Material.SOUL_SOIL; wall=Material.NETHER_BRICKS; trim=Material.CRYING_OBSIDIAN; light=Material.SOUL_LANTERN;}
            default -> {floor=Material.PURPUR_BLOCK; wall=Material.END_STONE_BRICKS; trim=Material.AMETHYST_BLOCK; light=Material.END_ROD;}
        }
        int bx=center.getBlockX(), by=center.getBlockY(), bz=center.getBlockZ();
        // 13x13 sanctuary floor, with a contrasting ritual pattern.
        for(int dx=-6;dx<=6;dx++) for(int dz=-6;dz<=6;dz++) {
            int ax=Math.abs(dx), az=Math.abs(dz);
            Material m=(ax==az || ax+az==6)?trim:floor;
            w.getBlockAt(bx+dx,by-1,bz+dz).setType(m,false);
        }
        // Ruined perimeter walls and four tall corner towers.
        for(int dx=-6;dx<=6;dx++) for(int dz=-6;dz<=6;dz++) {
            if(Math.abs(dx)!=6 && Math.abs(dz)!=6) continue;
            int height=((dx*dx+dz*dz)%3==0)?4:2;
            for(int h=0;h<height;h++) {
                if((dx+dz+h)%4==0) continue;
                w.getBlockAt(bx+dx,by+h,bz+dz).setType(wall,false);
            }
        }
        int[][] towers={{-5,-5},{-5,5},{5,-5},{5,5}};
        for(int[] t:towers) {
            for(int h=0;h<5;h++) w.getBlockAt(bx+t[0],by+h,bz+t[1]).setType(h==4?trim:wall,false);
            w.getBlockAt(bx+t[0],by+5,bz+t[1]).setType(light,false);
        }
        // Entrance arch on the south side.
        for(int dx=-2;dx<=2;dx++) {
            w.getBlockAt(bx+dx,by,bz+6).setType(wall,false);
            w.getBlockAt(bx+dx,by+4,bz+6).setType(trim,false);
        }
        for(int h=1;h<=3;h++) {
            w.getBlockAt(bx-2,by+h,bz+6).setType(wall,false);
            w.getBlockAt(bx+2,by+h,bz+6).setType(wall,false);
        }
        // Raised altar and a loot chest containing the matching summoning egg.
        for(int dx=-2;dx<=2;dx++) for(int dz=-2;dz<=2;dz++)
            w.getBlockAt(bx+dx,by,bz+dz).setType(trim,false);
        w.getBlockAt(bx,by+1,bz).setType(Material.CHISELED_STONE_BRICKS,false);
        w.getBlockAt(bx,by+2,bz).setType(light,false);
        w.getBlockAt(bx+3,by,bz).setType(Material.CHEST,false);
        BlockState state=w.getBlockAt(bx+3,by,bz).getState();
        if(state instanceof org.bukkit.block.Chest chest) {
            chest.getBlockInventory().addItem(createBossEgg(boss));
            chest.update(true,false);
        }
        w.spawnParticle(Particle.END_ROD,center.clone().add(0,2,0),24,2,0.4,2,0.02);
    }

    @EventHandler public void onJoin(PlayerJoinEvent e) {
        Player p=e.getPlayer();
        for(BossType boss:BossType.values()) p.discoverRecipe(new NamespacedKey(this,"ovo_"+boss.id));
        PlayerData d=getData(p);
        if(d.type==null){
            Bukkit.getScheduler().runTask(this,()->{
                if(p.isOnline() && getData(p).type==null){
                    p.sendMessage("§6§lRPGiga §eAntes de começar, escolha sua classe. Essa decisão é permanente!");
                    openClassMenu(p);
                }
            });
        } else applyPassive(p,d);
    }
    @EventHandler public void onClassMenuClose(InventoryCloseEvent e){
        if(!(e.getPlayer() instanceof Player p)) return;
        if(!e.getView().getTitle().equals(CLASS_MENU_TITLE) || getData(p).type!=null) return;
        Bukkit.getScheduler().runTask(this,()->{
            if(p.isOnline() && getData(p).type==null) openClassMenu(p);
        });
    }
    @EventHandler public void onQuit(PlayerQuitEvent e) {saveData();}

    @Override public List<String> onTabComplete(CommandSender sender,Command command,String alias,String[] args) {
        if(args.length==1) return List.of("classe","status","habilidade","boss","evoluir");
        if(args.length==2 && args[0].equalsIgnoreCase("boss")) return List.of("list","summon","compass");
        if(args.length==3 && args[0].equalsIgnoreCase("boss")) return Arrays.stream(BossType.values()).map(b->b.id).toList();
        return Collections.emptyList();
    }
}

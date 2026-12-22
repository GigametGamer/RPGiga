package io.github.gigametgamer.rpgiga;

import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.boss.*;
import org.bukkit.command.*;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.*;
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
        CICLOPE("ciclope","Ciclope", EntityType.GIANT, Material.ENDER_EYE, "Olho do Ciclope", ClassType.CAVALEIRO),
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
        if(args.length==0){openMenu(p);return true;}
        switch(args[0].toLowerCase(Locale.ROOT)) {
            case "classe" -> openClassMenu(p);
            case "status" -> showStatus(p);
            case "habilidade" -> useSkill(p);
            case "evoluir" -> evolve(p);
            case "boss" -> bossCommand(p,args);
            default -> openMenu(p);
        }
        return true;
    }

    private void bossCommand(Player p,String[] args) {
        if(args.length<2){p.sendMessage("§e/rpg boss list | summon <id> | compass <id>");return;}
        if(args[1].equalsIgnoreCase("list")) {
            for(BossType b:BossType.values()) p.sendMessage("§6"+b.id+" §7— "+b.title+" (§f"+b.relicName+"§7)");
        } else if(args[1].equalsIgnoreCase("summon")) {
            if(!p.hasPermission("rpgiga.admin")){p.sendMessage("§cSem permissao.");return;}
            if(args.length<3){p.sendMessage("§cUse /rpg boss summon <id>");return;}
            BossType b=BossType.parse(args[2]); if(b==null){p.sendMessage("§cChefe invalido.");return;}
            spawnBoss(p.getLocation(),b);
        } else if(args[1].equalsIgnoreCase("compass")) {
            if(args.length<3){p.sendMessage("§cUse /rpg boss compass <id>");return;}
            BossType b=BossType.parse(args[2]); Location loc=b==null?null:bossLocations.get(b.id);
            if(loc==null || loc.getWorld()==null){p.sendMessage("§cEsse chefe nao tem localizacao ativa.");return;}
            ItemStack compass=new ItemStack(Material.COMPASS); ItemMeta meta=compass.getItemMeta();
            meta.setDisplayName("§eRastreador: "+b.title); meta.setLore(List.of("§7Aponta para o chefe ativo.")); compass.setItemMeta(meta);
            p.getInventory().addItem(compass); p.setCompassTarget(loc); p.sendMessage("§aBussola individual recebida.");
        }
    }

    private void openMenu(Player p) {
        Inventory inv=Bukkit.createInventory(null,27,"§8RPGiga");
        inv.setItem(11,item(Material.WRITABLE_BOOK,"§aEscolher classe",List.of("§7Escolha seu caminho.")));
        inv.setItem(13,item(Material.PLAYER_HEAD,"§eMeu status",List.of("§7Veja seus atributos e nivel.")));
        inv.setItem(15,item(Material.BLAZE_POWDER,"§cHabilidade",List.of("§7Ative sua habilidade de classe.")));
        inv.setItem(22,item(Material.NETHER_STAR,"§dEvoluir classe",List.of("§7Use a reliquia do seu chefe.")));
        p.openInventory(inv);
    }
    private void openClassMenu(Player p) {
        Inventory inv=Bukkit.createInventory(null,27,"§8Escolha sua classe");
        int slot=10;
        for(ClassType c:ClassType.values()) {
            inv.setItem(slot,item(c.icon,"§e"+c.display,List.of("§7Habilidade: §f"+c.skill,"§7"+c.description,"§aClique para escolher")));
            slot++; if(slot==15) slot=19;
        }
        p.openInventory(inv);
    }
    private ItemStack item(Material mat,String name,List<String> lore) {
        ItemStack stack=new ItemStack(mat); ItemMeta meta=stack.getItemMeta();
        meta.setDisplayName(name); meta.setLore(lore); stack.setItemMeta(meta); return stack;
    }

    @EventHandler public void onMenuClick(InventoryClickEvent e) {
        if(!(e.getWhoClicked() instanceof Player p)) return;
        String title=e.getView().getTitle();
        if(!title.equals("§8RPGiga") && !title.equals("§8Escolha sua classe")) return;
        e.setCancelled(true);
        if(e.getCurrentItem()==null || !e.getCurrentItem().hasItemMeta()) return;
        String name=ChatColor.stripColor(e.getCurrentItem().getItemMeta().getDisplayName());
        if(title.equals("§8RPGiga")) {
            switch(name) {
                case "Escolher classe" -> openClassMenu(p);
                case "Meu status" -> showStatus(p);
                case "Habilidade" -> {p.closeInventory();useSkill(p);}
                case "Evoluir classe" -> {p.closeInventory();evolve(p);}
            }
        } else {
            ClassType chosen=ClassType.parse(name);
            if(chosen!=null) {
                PlayerData d=getData(p); d.type=chosen; d.level=1; d.xp=0; d.evolved=false; d.mana=100;
                p.closeInventory(); p.sendMessage("§aSua classe agora é §e"+chosen.display+"§a!");
                applyPassive(p,d); saveData();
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

    private void spawnBoss(Location at,BossType b) {
        LivingEntity mob=(LivingEntity)at.getWorld().spawnEntity(at,b.entity);
        mob.setCustomName("§c§l"+b.title); mob.setCustomNameVisible(true);
        double hp=switch(b){case DRAGAO->260;case CICLOPE->320;case PIRATA->220;case DEMONIO->240;case FEITICEIRO->210;};
        mob.setMaxHealth(hp); mob.setHealth(hp);
        mob.getPersistentDataContainer().set(bossKey,PersistentDataType.STRING,b.id);
        mob.setRemoveWhenFarAway(false);
        BossBar bar=Bukkit.createBossBar("§c"+b.title,BarColor.PURPLE,BarStyle.SEGMENTED_10);
        bar.setVisible(true); bossBars.put(mob.getUniqueId(),bar);
        new BukkitRunnable() {
            @Override public void run() {
                if(!mob.isValid() || mob.isDead()){bar.removeAll();bossBars.remove(mob.getUniqueId());cancel();return;}
                bar.setProgress(Math.max(0,Math.min(1,mob.getHealth()/mob.getMaxHealth())));
                for(Player p:mob.getWorld().getPlayers()) {
                    if(p.getLocation().distanceSquared(mob.getLocation())<50*50) bar.addPlayer(p);
                    else bar.removePlayer(p);
                }
            }
        }.runTaskTimer(this,0L,10L);
        bossLocations.put(b.id,at.clone());
        Bukkit.broadcastMessage("§6§lRPGiga §e"+b.title+" apareceu em §f"+at.getBlockX()+", "+at.getBlockY()+", "+at.getBlockZ()+"§e!");
    }

    @EventHandler public void onJoin(PlayerJoinEvent e) {applyPassive(e.getPlayer(),getData(e.getPlayer()));}
    @EventHandler public void onQuit(PlayerQuitEvent e) {saveData();}

    @Override public List<String> onTabComplete(CommandSender sender,Command command,String alias,String[] args) {
        if(args.length==1) return List.of("classe","status","habilidade","boss","evoluir");
        if(args.length==2 && args[0].equalsIgnoreCase("boss")) return List.of("list","summon","compass");
        if(args.length==3 && args[0].equalsIgnoreCase("boss")) return Arrays.stream(BossType.values()).map(b->b.id).toList();
        return Collections.emptyList();
    }
}

package io.github.gigametgamer.rpgiga;

import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.boss.*;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.command.*;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.*;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.*;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.*;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.*;

public final class RPGiga extends JavaPlugin implements Listener, CommandExecutor, TabCompleter {
    private final Map<UUID, PlayerData> data = new HashMap<>();
    private final Map<UUID, ActiveBoss> activeBosses = new HashMap<>();
    private final Map<UUID, BossRecord> bossRecords = new LinkedHashMap<>();
    private final Map<BlockPos, Material> arenaBlocks = new HashMap<>();
    private final Set<String> missingModels = new HashSet<>();
    private NamespacedKey bossKey;
    private NamespacedKey relicKey;
    private NamespacedKey eggKey;
    private NamespacedKey trackerKey;
    private ModelEngineHook modelEngine;
    private ResourcePackServer packServer;
    private boolean playersDirty;
    private Weapons weapons;
    private Skills skills;
    private Content content;
    private Mobs mobs;
    private Altar altar;
    private Regions regions;
    private WorldGen worldGen;
    private Guide guide;
    private Hud hud;

    enum ClassType {
        BARDO("Bardo", Material.NOTE_BLOCK),
        CAVALEIRO("Cavaleiro", Material.IRON_CHESTPLATE),
        ASSASSINO("Assassino", Material.IRON_SWORD),
        MAGO("Mago", Material.BLAZE_ROD),
        CURANDEIRO("Curandeiro", Material.GOLDEN_APPLE);

        final String display;
        final Material icon;
        ClassType(String display, Material icon) { this.display=display; this.icon=icon; }
        static ClassType parse(String s) {
            for (ClassType c : values()) if (c.name().equalsIgnoreCase(s) || c.display.equalsIgnoreCase(s)) return c;
            return null;
        }
    }
    enum BossType {
        DRAGAO("dragao","Dragão Ancião", EntityType.BLAZE, Material.DRAGON_BREATH, "Coração Dracônico", ClassType.MAGO),
        CICLOPE("ciclope","Ciclope", EntityType.RAVAGER, Material.ENDER_EYE, "Olho do Ciclope", ClassType.CAVALEIRO),
        PIRATA("pirata","Capitão Pirata", EntityType.PILLAGER, Material.TRIPWIRE_HOOK, "Gancho do Capitão", ClassType.ASSASSINO),
        DEMONIO("demonio","Demônio Mental", EntityType.VINDICATOR, Material.GHAST_TEAR, "Chifre do Demônio", ClassType.BARDO),
        FEITICEIRO("feiticeiro","Feiticeiro Antigo", EntityType.EVOKER, Material.AMETHYST_SHARD, "Runa Ancestral", ClassType.CURANDEIRO);
        final String id, title, relicName, model;
        final EntityType entity;
        final Material relic;
        final ClassType target;
        BossType(String id,String title,EntityType entity,Material relic,String relicName,ClassType target) {
            this.id=id; this.title=title; this.entity=entity; this.relic=relic; this.relicName=relicName; this.target=target;
            this.model=id.equals("pirata")?"capitao_pirata":id;
        }
        static BossType of(ClassType type) { for(BossType b:values()) if(b.target==type) return b; throw new IllegalArgumentException(); }
        static BossType parse(String id) {
            for (BossType b:values()) if (b.id.equalsIgnoreCase(id)) return b;
            return null;
        }
    }

    private record BlockPos(String world,int x,int y,int z) {
        static BlockPos of(Block b) { return new BlockPos(b.getWorld().getName(),b.getX(),b.getY(),b.getZ()); }
    }

    /** Chefe carregado: barra de vida e tarefa que controla os ataques. */
    private record ActiveBoss(BossBar bar,BukkitTask task) {}

    /** Chefe existente no mundo, mesmo com o chunk descarregado. Salvo em chefes.yml. */
    private static final class BossRecord {
        final BossType type;
        final Map<BlockPos,Material> arena=new LinkedHashMap<>();
        String world;
        double x,y,z;
        /** Ponto onde dorme e para onde volta. */
        double homeX,homeY,homeZ;
        boolean asleep, lair, old;
        /** Última vez em que a vida foi conferida, para recuperar também o tempo descarregado. */
        long checked=System.currentTimeMillis();
        void setHome(Location l) { homeX=l.getX(); homeY=l.getY(); homeZ=l.getZ(); }
        BossRecord(BossType type) { this.type=type; }
        void moveTo(Location l) { world=l.getWorld().getName(); x=l.getX(); y=l.getY(); z=l.getZ(); }
        Location location() { World w=world==null?null:Bukkit.getWorld(world); return w==null?null:new Location(w,x,y,z); }
    }

    static final class PlayerData {
        ClassType type;
        int level=1, xp=0, mana=100;
        boolean evolved=false;
        /** Ritual pago, mas ainda não concluído (saiu ou o servidor desligou no meio). */
        boolean evolving=false;
        final Set<String> defeated=new TreeSet<>();
    }

    @Override public void onLoad() { WorldGen.installDatapack(this,getFile().toPath()); }

    @Override public void onEnable() {
        bossKey=new NamespacedKey(this,"boss_id");
        relicKey=new NamespacedKey(this,"relic_id");
        eggKey=new NamespacedKey(this,"boss_egg");
        trackerKey=new NamespacedKey(this,"boss_tracker");
        saveDefaultConfig();
        weapons=new Weapons(this);
        getServer().getPluginManager().registerEvents(weapons,this);
        skills=new Skills(this);
        getServer().getPluginManager().registerEvents(skills,this);
        content=new Content(this);
        getServer().getPluginManager().registerEvents(content,this);
        registerBossEggRecipes();
        getServer().getMessenger().registerOutgoingPluginChannel(this,CATALOG_CHANNEL);
        loadData();
        loadBosses();
        setupModelEngine();
        mobs=new Mobs(this); altar=new Altar(this); regions=new Regions(this); worldGen=new WorldGen(this); guide=new Guide(this); hud=new Hud(this);
        for(Listener listener:List.of(mobs,altar,regions,worldGen,guide)) getServer().getPluginManager().registerEvents(listener,this);
        Objects.requireNonNull(getCommand("rpg")).setExecutor(this);
        Objects.requireNonNull(getCommand("rpg")).setTabCompleter(this);
        getServer().getPluginManager().registerEvents(this,this);
        new BukkitRunnable() {
            @Override public void run() {
                for (Player p : Bukkit.getOnlinePlayers()) {
                    PlayerData d=getData(p);
                    int mana=Math.min(maxMana(p),d.mana+2);
                    if(mana!=d.mana) { d.mana=mana; playersDirty=true; }
                    applyPassive(p,d);
                }
            }
        }.runTaskTimer(this,20L,40L);
        Bukkit.getScheduler().runTaskTimer(this,()->{ if(playersDirty) saveData(); if(!bossRecords.isEmpty()) saveBosses(); },1200L,1200L);
        Bukkit.getScheduler().runTaskTimer(this,this::updateTrackers,20L,20L);
        for(World w:Bukkit.getWorlds()) for(LivingEntity mob:w.getLivingEntities()) resumeBoss(mob);
        getLogger().info("RPGiga habilitado.");
    }

    @Override public void onDisable() {
        if(altar!=null) altar.stop();
        for(UUID id:List.copyOf(activeBosses.keySet())) {
            Entity mob=Bukkit.getEntity(id); BossRecord rec=bossRecords.get(id);
            if(mob!=null && rec!=null) rec.moveTo(mob.getLocation());
            deactivateBoss(id);
        }
        saveData();
        saveBosses();
        if(packServer!=null) packServer.stop();
    }

    private void setupModelEngine() {
        var plugin=getServer().getPluginManager().getPlugin("ModelEngine");
        if(plugin==null) getLogger().info("ModelEngine ausente: chefes usarao a aparencia vanilla.");
        else if(getConfig().getBoolean("modelos-3d",true)) {
            try { modelEngine=ModelEngineHook.create(plugin); getLogger().info("ModelEngine conectado."); }
            catch(ReflectiveOperationException | LinkageError ex) { getLogger().warning("ModelEngine incompativel, usando aparencia vanilla: "+ex); }
        }
        if((modelEngine!=null || getConfig().getBoolean("modelos-de-itens",true)) && getConfig().getBoolean("resource-pack.ativo",true)) {
            int port=getConfig().getInt("resource-pack.porta",8163);
            try {
                packServer=new ResourcePackServer(modelEngine==null?null:plugin.getDataFolder().toPath().resolve("resource pack.zip"),getFile().toPath(),port);
                getLogger().info("Resource pack disponivel na porta "+port+".");
            } catch(IOException | IllegalArgumentException ex) { getLogger().warning("Nao foi possivel abrir a porta "+port+" do resource pack: "+ex.getMessage()); }
        }
    }

    private void sendResourcePack(Player p) {
        if(packServer==null) return;
        try {
            ResourcePackServer.Pack pack=packServer.refresh();
            if(pack==null) return;
            String url=getConfig().getString("resource-pack.url-publica","").trim();
            if(url.isEmpty()) {
                var address=p.getVirtualHost();
                String host=address==null?"localhost":address.getHostString();
                if(host.contains(":")) host="["+host+"]";
                url="http://"+host+":"+getConfig().getInt("resource-pack.porta",8163)+ResourcePackServer.PATH;
            }
            p.setResourcePack(url,pack.sha1(),"§dModelos 3D dos chefes do RPGiga",getConfig().getBoolean("resource-pack.obrigatorio",false));
        } catch(IOException | IllegalArgumentException ex) { getLogger().warning("Falha ao enviar o resource pack: "+ex.getMessage()); }
    }

    @EventHandler public void onPackStatus(PlayerResourcePackStatusEvent e) {
        if(packServer!=null && e.getStatus()==PlayerResourcePackStatusEvent.Status.FAILED_DOWNLOAD)
            getLogger().warning(e.getPlayer().getName()+" nao conseguiu baixar o resource pack. Confira resource-pack.porta e url-publica no config.yml.");
    }

    PlayerData getData(Player p) { return data.computeIfAbsent(p.getUniqueId(), id -> new PlayerData()); }
    private void loadData() {
        if (!new java.io.File(getDataFolder(),"players.yml").exists()) return;
        var file=new org.bukkit.configuration.file.YamlConfiguration();
        try { file.load(new java.io.File(getDataFolder(),"players.yml")); }
        catch (Exception ex) { preserveBrokenFile("players.yml",ex); return; }
        for (String id:file.getKeys(false)) {
            try {
                PlayerData d=new PlayerData();
                d.type=ClassType.parse(file.getString(id+".class",""));
                d.level=file.getInt(id+".level",1);
                d.xp=file.getInt(id+".xp",0);
                d.mana=file.getInt(id+".mana",100);
                d.evolved=file.getBoolean(id+".evolved",false);
                d.evolving=file.getBoolean(id+".evolving",false);
                d.defeated.addAll(file.getStringList(id+".defeated"));
                data.put(UUID.fromString(id),d);
            } catch (Exception ex) { getLogger().warning("Jogador ignorado em players.yml ("+id+"): "+ex.getMessage()); }
        }
    }

    /** Guarda uma cópia do arquivo ilegível antes que ele seja sobrescrito. */
    private void preserveBrokenFile(String name,Exception cause) {
        File broken=new File(getDataFolder(),name), copy=new File(getDataFolder(),name+".corrompido-"+System.currentTimeMillis());
        getLogger().severe("Nao foi possivel carregar "+name+": "+cause.getMessage());
        try { Files.copy(broken.toPath(),copy.toPath()); getLogger().severe("Copia preservada em "+copy.getName()+"."); }
        catch(IOException ex) { throw new IllegalStateException("Sem copia de seguranca de "+name+"; RPGiga desativado para nao perder dados.",ex); }
    }

    /** Grava em um temporário e troca, para nunca deixar o arquivo pela metade. */
    boolean saveYaml(org.bukkit.configuration.file.YamlConfiguration yaml,String name) {
        File target=new File(getDataFolder(),name), temp=new File(getDataFolder(),name+".tmp");
        try { yaml.save(temp); Files.move(temp.toPath(),target.toPath(),StandardCopyOption.REPLACE_EXISTING); return true; }
        catch(IOException ex) { getLogger().severe("Falha ao salvar "+name+": "+ex.getMessage()); return false; }
    }

    org.bukkit.configuration.file.YamlConfiguration readYaml(String name) {
        var file=new org.bukkit.configuration.file.YamlConfiguration(); File source=new File(getDataFolder(),name);
        if(source.exists()) try { file.load(source); } catch(Exception ex) { preserveBrokenFile(name,ex); return new org.bukkit.configuration.file.YamlConfiguration(); }
        return file;
    }

    private void loadBosses() {
        File source=new File(getDataFolder(),"chefes.yml");
        if(!source.exists()) return;
        var file=new org.bukkit.configuration.file.YamlConfiguration();
        try { file.load(source); } catch(Exception ex) { preserveBrokenFile("chefes.yml",ex); return; }
        for(String id:file.getKeys(false)) {
            try {
                UUID uuid=UUID.fromString(id);
                BossType type=BossType.parse(file.getString(id+".tipo",""));
                if(type==null) continue;
                BossRecord rec=new BossRecord(type);
                rec.world=file.getString(id+".mundo"); rec.x=file.getDouble(id+".x"); rec.y=file.getDouble(id+".y"); rec.z=file.getDouble(id+".z");
                rec.old=!file.contains(id+".casa");
                List<Double> home=file.getDoubleList(id+".casa");
                if(home.size()==3) { rec.homeX=home.get(0); rec.homeY=home.get(1); rec.homeZ=home.get(2); }
                rec.asleep=file.getBoolean(id+".dormindo"); rec.lair=file.getBoolean(id+".da-regiao"); rec.checked=file.getLong(id+".conferido",System.currentTimeMillis());
                String arenaWorld=file.getString(id+".arena-mundo",rec.world);
                for(String line:file.getStringList(id+".arena")) {
                    String[] v=line.split(" ");
                    rec.arena.put(new BlockPos(arenaWorld,Integer.parseInt(v[0]),Integer.parseInt(v[1]),Integer.parseInt(v[2])),Material.valueOf(v[3]));
                }
                bossRecords.put(uuid,rec); arenaBlocks.putAll(rec.arena);
            } catch(RuntimeException ex) { getLogger().warning("Chefe ignorado em chefes.yml ("+id+"): "+ex.getMessage()); }
        }
    }
    private void saveBosses() {
        if(!getDataFolder().exists()) getDataFolder().mkdirs();
        var file=new org.bukkit.configuration.file.YamlConfiguration();
        for(var entry:bossRecords.entrySet()) {
            String id=entry.getKey().toString(); BossRecord rec=entry.getValue();
            file.set(id+".tipo",rec.type.id); file.set(id+".mundo",rec.world);
            file.set(id+".x",rec.x); file.set(id+".y",rec.y); file.set(id+".z",rec.z);
            if(!rec.old) file.set(id+".casa",List.of(rec.homeX,rec.homeY,rec.homeZ));
            file.set(id+".dormindo",rec.asleep); file.set(id+".da-regiao",rec.lair); file.set(id+".conferido",rec.checked);
            if(rec.arena.isEmpty()) continue;
            file.set(id+".arena-mundo",rec.arena.keySet().iterator().next().world());
            file.set(id+".arena",rec.arena.entrySet().stream().map(a->a.getKey().x()+" "+a.getKey().y()+" "+a.getKey().z()+" "+a.getValue().name()).toList());
        }
        saveYaml(file,"chefes.yml");
    }

    private void saveData() {
        if (!getDataFolder().exists()) getDataFolder().mkdirs();
        var file=new org.bukkit.configuration.file.YamlConfiguration();
        for (var entry:data.entrySet()) {
            String path=entry.getKey().toString(); PlayerData d=entry.getValue();
            if(d.type!=null) file.set(path+".class",d.type.name());
            file.set(path+".level",d.level); file.set(path+".xp",d.xp);
            file.set(path+".mana",d.mana); file.set(path+".evolved",d.evolved);
            if(d.evolving) file.set(path+".evolving",true);
            if(!d.defeated.isEmpty()) file.set(path+".defeated",List.copyOf(d.defeated));
        }
        if(saveYaml(file,"players.yml")) playersDirty=false;
    }

    @Override public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player p)) {
            if(args.length==3 && args[0].equalsIgnoreCase("boss") && args[1].equalsIgnoreCase("summon")) {
                BossType b=BossType.parse(args[2]); if(b==null){sender.sendMessage("Chefe invalido.");return true;}
                String reason=summonBlockReason(b,Bukkit.getWorlds().get(0)); if(reason!=null){sender.sendMessage(reason);return true;}
                spawnBoss(Bukkit.getWorlds().get(0).getSpawnLocation(),b); sender.sendMessage("Chefe invocado."); return true;
            }
            if(args.length==3 && args[0].equalsIgnoreCase("arma")) { weaponCommand(sender,args); return true; }
            sender.sendMessage("Use este comando dentro do jogo."); return true;
        }
        if(args.length==0){if(getData(p).type==null) openClassMenu(p); else openMenu(p);return true;}
        switch(args[0].toLowerCase(Locale.ROOT)) {
            case "classe" -> openClassMenu(p);
            case "status" -> statusLines(p).forEach(p::sendMessage);
            case "habilidade","habilidades" -> skillCommand(p,args);
            case "evoluir" -> explainEvolution(p);
            case "boss" -> bossCommand(p,args);
            case "arma" -> weaponCommand(p,args);
            case "catalogo" -> guide.openCatalog(p);
            default -> openMenu(p);
        }
        return true;
    }

    /** Ovos só para quem já derrotou o chefe; bússolas para todos. */
    private void registerBossEggRecipes() {
        addBossRecipes(BossType.DRAGAO,new String[]{" B ","DND"," G "},Map.of('B',Material.BLAZE_POWDER,'D',Material.DRAGON_BREATH,'N',Material.NETHER_STAR,'G',Material.GHAST_TEAR),Material.ENDER_PEARL,Material.OBSIDIAN);
        addBossRecipes(BossType.CICLOPE,new String[]{" I ","EOD"," I "},Map.of('I',Material.IRON_BLOCK,'E',Material.ENDER_EYE,'O',Material.OBSIDIAN,'D',Material.DIAMOND),Material.MOSSY_COBBLESTONE,Material.IRON_INGOT);
        addBossRecipes(BossType.PIRATA,new String[]{" G ","CTC"," G "},Map.of('G',Material.GOLD_INGOT,'C',Material.CROSSBOW,'T',Material.TRIPWIRE_HOOK),Material.GOLD_INGOT,Material.PAPER);
        addBossRecipes(BossType.DEMONIO,new String[]{" S ","GNG"," S "},Map.of('S',Material.SOUL_SAND,'G',Material.GHAST_TEAR,'N',Material.NETHERITE_SCRAP),Material.QUARTZ,Material.NETHER_BRICK);
        addBossRecipes(BossType.FEITICEIRO,new String[]{" A ","ELE"," T "},Map.of('A',Material.AMETHYST_SHARD,'E',Material.ENCHANTED_BOOK,'L',Material.LAPIS_LAZULI,'T',Material.TOTEM_OF_UNDYING),Material.AMETHYST_SHARD,Material.DARK_OAK_LOG);
    }
    private void addBossRecipes(BossType boss,String[] eggShape,Map<Character,Object> egg,Material compassTop,Material compassSide) {
        content.addRecipe("ovo_"+boss.id,createBossEgg(boss),eggShape,egg);
        content.addRecipe("bussola_"+boss.id,createTracker(boss,null),new String[]{" T ","SCS"," T "},Map.of('T',compassTop,'S',compassSide,'C',Material.COMPASS));
    }
    boolean canCraft(Player p,String recipe) { return !recipe.startsWith("ovo_") || getData(p).defeated.contains(recipe.substring(4)); }
    /** Mostra no livro de receitas só o que o jogador já pode fazer. */
    private void syncRecipes(Player p) {
        for(String id:content.recipes.keySet()) { NamespacedKey key=new NamespacedKey(this,id); if(canCraft(p,id)) p.discoverRecipe(key); else p.undiscoverRecipe(key); }
    }

    // ---- usado pelas outras partes do plugin

    Content content() { return content; }
    Skills skills() { return skills; }
    Hud hud() { return hud; }
    int maxMana(Player p) { return 100+(getData(p).level-1)*2+content.manaBonus(p); }
    void addMana(Player p,int amount) { PlayerData d=getData(p); d.mana=(int)Math.min(maxMana(p),(long)d.mana+amount); playersDirty=true; }
    void saveNow() { saveData(); }
    boolean isSkillItem(ItemStack stack) { return skills.isSkillItem(stack); }
    /** Etiqueta que identifica um item do RPGiga, ou null para itens comuns. */
    private String ownTag(ItemStack stack) {
        if(stack==null || !stack.hasItemMeta()) return null;
        var data=stack.getItemMeta().getPersistentDataContainer();
        for(NamespacedKey key:data.getKeys()) if(key.getNamespace().equals(eggKey.getNamespace())) { String value=data.get(key,PersistentDataType.STRING); if(value!=null) return key.getKey()+":"+value; }
        return null;
    }
    boolean isOwnItem(ItemStack stack) { return ownTag(stack)!=null; }
    boolean sameItem(ItemStack wanted,ItemStack found) {
        String a=ownTag(wanted), b=ownTag(found);
        return a==null?b==null && wanted.getType()==found.getType():a.equals(b);
    }
    String nameOf(ItemStack stack) {
        return stack.hasItemMeta() && stack.getItemMeta().hasDisplayName()?stack.getItemMeta().getDisplayName():switch(stack.getType()) {
            case BLAZE_ROD -> "Vara de Blaze"; case IRON_BLOCK -> "Bloco de Ferro"; case ENDER_PEARL -> "Pérola do Ender"; case GOLD_BLOCK -> "Bloco de Ouro"; case GHAST_TEAR -> "Lágrima de Ghast";
            case AMETHYST_SHARD -> "Fragmento de Ametista"; case GOLDEN_APPLE -> "Maçã Dourada"; case GLISTERING_MELON_SLICE -> "Melancia Reluzente"; default -> stack.getType().name(); };
    }
    boolean hasBoss(BossType type) { return bossRecords.values().stream().anyMatch(rec->rec.type==type && !rec.old); }
    boolean applyMobModel(LivingEntity mob,String model,double scale,boolean lastTry) {
        if(modelEngine==null) return true;
        try {
            if(modelEngine.apply(mob,model,scale)) return true;
            if(lastTry && missingModels.add(model)) getLogger().warning("Modelo "+model+" nao encontrado em plugins/ModelEngine/blueprints; usando aparencia vanilla.");
        } catch(ReflectiveOperationException ex) { // durante a importação o ModelEngine recusa; tenta de novo
            if(lastTry && missingModels.add(model)) getLogger().warning("Falha ao aplicar o modelo "+model+": "+(ex.getCause()!=null?ex.getCause():ex)); }
        return lastTry;
    }
    void playMobAttack(Entity mob,String model) {
        if(modelEngine!=null) try { modelEngine.play(mob,model,"attack"); } catch(ReflectiveOperationException ignored) { /* só visual */ }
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

    void setCustomModel(ItemMeta meta,String path) {
        if(getConfig().getBoolean("modelos-de-itens",true)) meta.setItemModel(new NamespacedKey(this,path));
    }

    Weapons weapons() { return weapons; }

    /** Desconta a mana, ou devolve false se não houver o bastante. */
    boolean spendMana(Player p,int amount) {
        PlayerData d=getData(p);
        if(d.mana<amount) return false;
        d.mana-=amount; playersDirty=true;
        return true;
    }

    private ItemStack createBossEgg(BossType boss) {
        ItemStack egg=new ItemStack(bossEggMaterial(boss));
        ItemMeta meta=egg.getItemMeta();
        meta.setDisplayName("§d§l✦ Ovo: "+boss.title+" ✦");
        meta.setLore(List.of("§8━━━━━━━━━━━━━━━━━━","§7Um selo arcano que aprisiona", "§7a essência de um chefe lendário."," ","§eClique com o botão direito", "§epara invocar este chefe.","§cAtenção: o ovo será consumido!","§8━━━━━━━━━━━━━━━━━━"));
        meta.getPersistentDataContainer().set(eggKey,PersistentDataType.STRING,boss.id);
        setCustomModel(meta,"egg/"+boss.id);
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
        String reason=summonBlockReason(boss,p.getWorld()); if(reason!=null){p.sendMessage(reason);return;}
        try {
            Location spawn=playerBossSpawn(p,boss);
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

    /** /rpg habilidade [número]: usa a habilidade; sem número, lista e repõe os itens. */
    private void skillCommand(Player p,String[] args) {
        PlayerData d=getData(p);
        if(d.type==null) { p.sendMessage("§cEscolha uma classe primeiro: /rpg classe"); return; }
        List<Skills.Skill> all=Skills.Skill.of(d.type);
        if(args.length>1) {
            int number; try { number=Integer.parseInt(args[1]); } catch(NumberFormatException ex) { number=0; }
            if(number<1 || number>all.size()) p.sendMessage("§cUse /rpg habilidade <1 a "+all.size()+">"); else skills.use(p,all.get(number-1));
            return;
        }
        int number=1;
        for(String line:Skills.summary(d.type)) p.sendMessage("§f"+number++ +". "+line);
        skills.ensureItems(p);
    }

    private void weaponCommand(CommandSender sender,String[] args) {
        if(args.length<2 || args[1].equalsIgnoreCase("list")) {
            for(Weapons.Type t:Weapons.Type.values()) sender.sendMessage(t.color+t.title+" §7("+t.id+") — "+t.skill+": "+t.description+" §8["+BossType.parse(t.boss).title+" • "+weaponClass(t).display+"]");
            return;
        }
        if(!sender.hasPermission("rpgiga.admin")) { sender.sendMessage("§cSem permissao."); return; }
        Weapons.Type type=Weapons.Type.parse(args[1]);
        Player target=args.length>2?Bukkit.getPlayerExact(args[2]):sender instanceof Player self?self:null;
        if(type==null) { sender.sendMessage("§cArma invalida. Use /rpg arma list"); return; }
        if(target==null) { sender.sendMessage("§cJogador nao encontrado."); return; }
        for(ItemStack rest:target.getInventory().addItem(weapons.create(type)).values()) target.getWorld().dropItemNaturally(target.getLocation(),rest);
        sender.sendMessage("§a"+type.title+" entregue a "+target.getName()+".");
    }

    private void bossCommand(Player p,String[] args) {
        if(args.length<2){p.sendMessage("§e/rpg boss list | summon <id> | compass <id>");return;}
        if(args[1].equalsIgnoreCase("list")) {
            for(BossType b:BossType.values()) p.sendMessage("§6"+b.id+" §7— "+b.title+" (§f"+b.relicName+"§7)");
        } else if(args[1].equalsIgnoreCase("summon")) {
            if(!p.hasPermission("rpgiga.admin")){p.sendMessage("§cSem permissao.");return;}
            if(args.length<3){p.sendMessage("§cUse /rpg boss summon <id>");return;}
            BossType b=BossType.parse(args[2]); if(b==null){p.sendMessage("§cChefe invalido.");return;}
            String reason=summonBlockReason(b,p.getWorld()); if(reason!=null){p.sendMessage(reason);return;}
            try {
                spawnBoss(playerBossSpawn(p,b),b);
                p.sendMessage("§a[ RPGiga ] §fComando de invocação executado para §e"+b.title+"§f.");
            } catch (Throwable ex) {
                p.sendMessage("§c[ RPGiga ] Falha ao invocar "+b.title+": "+ex.getClass().getSimpleName());
                p.sendMessage("§7Confira o console do servidor para ver o erro completo.");
                getLogger().severe("Falha ao invocar o boss "+b.id+" para "+p.getName()+": "+ex.getMessage());
                ex.printStackTrace();
            }
        } else if(args[1].equalsIgnoreCase("compass")) {
            if(args.length<3){p.sendMessage("§cUse /rpg boss compass <id>");return;}
            BossType b=BossType.parse(args[2]); Location loc=b==null?null:findBoss(b,p.getLocation());
            if(loc==null){p.sendMessage("§cEsse chefe nao tem localizacao ativa.");return;}
            ItemStack compass=createTracker(b,loc);
            for(ItemStack rest:p.getInventory().addItem(compass).values()) p.getWorld().dropItemNaturally(p.getLocation(),rest);
            p.sendMessage("§aBussola individual recebida.");
        }
    }

    /** @param target posição do chefe, ou null se ele não estiver ativo (a bússola se ajusta sozinha depois) */
    ItemStack createTracker(BossType b,Location target) {
        ItemStack compass=new ItemStack(Material.COMPASS); CompassMeta meta=(CompassMeta)compass.getItemMeta();
        meta.setDisplayName("§eBússola: "+b.title); meta.setLore(trackerLore(b)); setCustomModel(meta,"compass/"+b.id);
        meta.getPersistentDataContainer().set(trackerKey,PersistentDataType.STRING,b.id);
        if(target!=null) { meta.setLodestone(target); meta.setLodestoneTracked(false); }
        compass.setItemMeta(meta);
        return compass;
    }

    private static List<String> trackerLore(BossType b) { return List.of("§7Aponta para a região do chefe:","§f"+Regions.regionName(b),"§8Funciona na dimensão dele."); }

    /** Canal lido pelo mod RPGiga Criativo (pasta cliente-fabric). */
    private static final String CATALOG_CHANNEL="rpgiga:catalogo";

    /** Todos os itens próprios do RPGiga: ovos, relíquias, armas, bússolas, materiais, blocos e criaturas. */
    List<ItemStack> catalogItems() {
        List<ItemStack> items=new ArrayList<>();
        for(BossType b:BossType.values()) items.add(createBossEgg(b));
        for(BossType b:BossType.values()) items.add(createRelic(b));
        for(Weapons.Type t:Weapons.Type.values()) items.add(weapons.create(t));
        for(BossType b:BossType.values()) items.add(createTracker(b,null));
        for(Content.Item t:Content.Item.values()) items.add(content.create(t));
        for(Content.Tile t:Content.Tile.values()) items.add(content.create(t));
        for(Mobs.Kind k:Mobs.Kind.values()) items.add(mobs.createEgg(k));
        return items;
    }
    /** Envia o catálogo ao mod do cliente: para cada item, tamanho (int) e bytes. */
    private void sendCatalog(Player p) {
        if(!p.isOnline() || !p.getListeningPluginChannels().contains(CATALOG_CHANNEL)) return;
        java.io.ByteArrayOutputStream bytes=new java.io.ByteArrayOutputStream();
        try(java.io.DataOutputStream out=new java.io.DataOutputStream(bytes)) {
            for(ItemStack item:catalogItems()) { byte[] data=item.serializeAsBytes(); out.writeInt(data.length); out.write(data); }
        } catch(java.io.IOException ex) { throw new java.io.UncheckedIOException(ex); }
        p.sendPluginMessage(this,CATALOG_CHANNEL,bytes.toByteArray());
    }
    @EventHandler public void onChannel(PlayerRegisterChannelEvent e) {
        if(e.getChannel().equals(CATALOG_CHANNEL)) Bukkit.getScheduler().runTask(this,()->sendCatalog(e.getPlayer()));
    }

    /** Posição do chefe desse tipo mais próximo, priorizando o mesmo mundo. */
    private Location findBoss(BossType type,Location from) {
        Location best=null; double bestDistance=Double.MAX_VALUE;
        for(BossRecord rec:bossRecords.values()) {
            Location loc=rec.type==type && !rec.old?rec.location():null;
            if(loc==null) continue;
            double distance=loc.getWorld().equals(from.getWorld())?loc.distanceSquared(from):Double.MAX_VALUE;
            if(best==null || distance<bestDistance) { best=loc; bestDistance=distance; }
        }
        if(best!=null) return best;
        Regions.Lair lair=regions.of(type);
        return lair==null || lair.defeated?null:lair.location();
    }

    private void updateTrackers() {
        for(Player p:Bukkit.getOnlinePlayers()) {
            ItemStack[] items=p.getInventory().getContents();
            for(int slot=0;slot<items.length;slot++) {
                ItemStack stack=items[slot];
                if(stack==null || stack.getType()!=Material.COMPASS || !(stack.getItemMeta() instanceof CompassMeta meta)) continue;
                String id=meta.getPersistentDataContainer().get(trackerKey,PersistentDataType.STRING);
                BossType type=id==null?null:BossType.parse(id);
                if(type==null) continue;
                if(!trackerLore(type).equals(meta.getLore())) { // bússola de versão antiga
                    meta.setDisplayName("§eBússola: "+type.title); meta.setLore(trackerLore(type)); setCustomModel(meta,"compass/"+type.id);
                    stack.setItemMeta(meta); p.getInventory().setItem(slot,stack);
                }
                Location target=findBoss(type,p.getLocation()), current=meta.hasLodestone()?meta.getLodestone():null;
                if(target==null) {
                    if(!meta.hasLodestone()) continue;
                    meta.setLodestone(null);
                } else {
                    // Só atualiza quando o chefe andou, para o item não "piscar" na mão.
                    if(current!=null && target.getWorld().equals(current.getWorld()) && current.distanceSquared(target)<9) continue;
                    meta.setLodestone(target); meta.setLodestoneTracked(false);
                }
                stack.setItemMeta(meta); p.getInventory().setItem(slot,stack);
            }
        }
    }

    private String summonBlockReason(BossType b,World world) {
        if(world.getDifficulty()==Difficulty.PEACEFUL) return "§cChefes nao sobrevivem na dificuldade pacifica. Use /difficulty easy.";
        int limit=Math.max(1,getConfig().getInt("max-chefes-por-tipo",1));
        List<BossRecord> same=bossRecords.values().stream().filter(rec->rec.type==b && !rec.old).toList();
        if(same.size()<limit) return null;
        BossRecord rec=same.get(0);
        return "§c"+b.title+" ja esta ativo em "+rec.world+" "+(int)Math.floor(rec.x)+", "+(int)Math.floor(rec.y)+", "+(int)Math.floor(rec.z)+". Derrote-o antes de invocar outro.";
    }

    private static final String CLASS_MENU_TITLE="§8✦ §5ESCOLHA SUA CLASSE §8✦";
    private void openMenu(Player p) { guide.openMain(p); }

    /** A classe é permanente, exceto no criativo, onde pode ser trocada à vontade. */
    private boolean canPickClass(Player p) { return getData(p).type==null || p.getGameMode()==GameMode.CREATIVE; }
    ClassType weaponClass(Weapons.Type weapon) { return BossType.parse(weapon.boss).target; }

    void openClassMenu(Player p) {
        PlayerData d=getData(p);
        if(!canPickClass(p)){p.sendMessage("§cSua classe já está definida: §e"+d.type.display+"§c. Só dá para trocar no modo criativo.");return;}
        boolean creative=p.getGameMode()==GameMode.CREATIVE;
        Inventory inv=Bukkit.createInventory(null,54,CLASS_MENU_TITLE);
        fillFrame(inv,Material.BLACK_STAINED_GLASS_PANE);
        inv.setItem(4,glowItem(Material.NETHER_STAR,"§d§lESCOLHA SEU DESTINO",List.of("§7Esta decisão define seu estilo de jogo.",creative?"§aNo criativo você pode trocar quando quiser.":"§cAtenção: não será possível trocar depois!")));
        int[] slots={20,22,24,30,32};
        int i=0;
        for(ClassType c:ClassType.values()){
            List<String> lore=new ArrayList<>();
            lore.add("§8━━━━━━━━━━━━━━━━");
            lore.addAll(Skills.summary(c));
            lore.add(" ");
            lore.add("§eClique para escolher esta classe");
            inv.setItem(slots[i++],glowItem(c.icon,"§6§l"+c.display,lore));
        }
        if(creative) inv.setItem(49,item(Material.COMMAND_BLOCK,"§aModo criativo",List.of("§7Troque de classe quando quiser.","§7Nível e evolução são mantidos.")));
        else inv.setItem(49,item(Material.BARRIER,"§cEscolha permanente",List.of("§7Pense bem antes de selecionar.","§7Você não poderá trocar de classe.")));
        p.openInventory(inv);
    }
    private void fillFrame(Inventory inv,Material material){
        ItemStack pane=item(material," ",List.of());
        for(int slot=0;slot<inv.getSize();slot++){
            int row=slot/9,col=slot%9;
            if(row==0||row==inv.getSize()/9-1||col==0||col==8) inv.setItem(slot,pane);
        }
    }
    static ItemStack glowItem(Material mat,String name,List<String> lore){
        ItemStack stack=item(mat,name,lore);
        ItemMeta meta=stack.getItemMeta();
        meta.addEnchant(Enchantment.UNBREAKING,1,true);
        meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
        stack.setItemMeta(meta);
        return stack;
    }
    static ItemStack item(Material mat,String name,List<String> lore) {
        ItemStack stack=new ItemStack(mat); ItemMeta meta=stack.getItemMeta();
        meta.setDisplayName(name); meta.setLore(lore); stack.setItemMeta(meta); return stack;
    }

    @EventHandler public void onMenuClick(InventoryClickEvent e) {
        if(!(e.getWhoClicked() instanceof Player p)) return;
        String title=e.getView().getTitle();
        if(!title.equals(CLASS_MENU_TITLE)) return;
        e.setCancelled(true);
        if(e.getCurrentItem()==null || !e.getCurrentItem().hasItemMeta()) return;
        String name=ChatColor.stripColor(e.getCurrentItem().getItemMeta().getDisplayName());
        {
            ClassType chosen=ClassType.parse(name);
            if(chosen!=null) {
                PlayerData d=getData(p);
                if(!canPickClass(p)){p.closeInventory();p.sendMessage("§cSua classe já foi definida. Só dá para trocar no modo criativo.");return;}
                if(d.type!=null) {
                    d.type=chosen; playersDirty=true;
                    p.closeInventory(); applyPassive(p,d); skills.ensureItems(p); saveData();
                    p.sendMessage("§6§lRPGiga §aSua classe agora é §e§l"+chosen.display+"§a.");
                    return;
                }
                d.type=chosen; d.level=1; d.xp=0; d.evolved=false; d.mana=100;
                p.closeInventory();
                p.sendMessage("§6§lRPGiga §aVocê escolheu §e§l"+chosen.display+"§a! Sua jornada começou.");
                applyPassive(p,d); skills.ensureItems(p); saveData(); openMenu(p);
                p.sendMessage("§eSuas habilidades estão na barra de itens: segure e clique com o botão direito.");
            }
        }
    }

    List<String> statusLines(Player p) {
        PlayerData d=getData(p);
        return List.of("§6§lRPGiga §7— §f"+(d.type==null?"Sem classe":d.type.display),
            "§eNível: §f"+d.level+" §7| §eXP: §f"+d.xp+"/"+xpNeeded(d.level),
            "§9Mana: §f"+d.mana+"/"+maxMana(p)+" §7| §dEvoluído: "+(d.evolved?"§asim":"§cnão"),
            "§7Força: §f"+(d.type==null?0:baseDamage(d))+" §7| Defesa: §f"+(d.type==null?0:defense(d)));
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

    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void onBossHit(EntityDamageByEntityEvent e) {
        Entity source=e.getDamager() instanceof Projectile shot && shot.getShooter() instanceof Entity shooter?shooter:e.getDamager();
        BossType type=bossTypeOf(source);
        if(type!=null) playAttack(source,type);
    }
    private void playAttack(Entity boss,BossType type) {
        if(modelEngine==null) return;
        try { modelEngine.play(boss,type.model,"attack"); }
        catch(ReflectiveOperationException ex) { getLogger().warning("Falha na animacao de "+type.model+": "+(ex.getCause()!=null?ex.getCause():ex)); }
    }

    @EventHandler public void onKill(EntityDeathEvent e) {
        LivingEntity dead=e.getEntity();
        String bossId=dead.getPersistentDataContainer().get(bossKey,PersistentDataType.STRING);
        if(bossId!=null) {
            BossType b=BossType.parse(bossId);
            if(b!=null) {
                dead.getWorld().dropItemNaturally(dead.getLocation(),createRelic(b));
                ItemStack weapon=weapons.rollDrop(b.id);
                if(weapon!=null) dead.getWorld().dropItemNaturally(dead.getLocation(),weapon);
                Content.Item essence=switch(b) { case DRAGAO -> Content.Item.ESCAMA_DRACONICA; case CICLOPE -> Content.Item.SEIVA_ANCESTRAL; case PIRATA -> Content.Item.OSSO_AMALDICOADO; case DEMONIO -> Content.Item.BRASA_INFERNAL; case FEITICEIRO -> Content.Item.POEIRA_ARCANA; };
                e.getDrops().clear();
                dead.getWorld().dropItemNaturally(dead.getLocation(),content.create(essence,3+new Random().nextInt(3)));
                if(b==BossType.DRAGAO) dead.getWorld().dropItemNaturally(dead.getLocation(),new ItemStack(Material.DRAGON_BREATH,6));
                Set<Player> heroes=new LinkedHashSet<>();
                if(dead.getKiller()!=null) heroes.add(dead.getKiller());
                for(Player p:dead.getWorld().getPlayers()) if(p.getGameMode()!=GameMode.SPECTATOR && p.getLocation().distanceSquared(dead.getLocation())<2500) heroes.add(p);
                for(Player p:heroes) {
                    giveXp(p,150);
                    if(!getData(p).defeated.add(b.id)) continue;
                    playersDirty=true; p.discoverRecipe(new NamespacedKey(this,"ovo_"+b.id));
                    p.sendMessage("§d§lRPGiga §aReceita liberada na bancada: §fOvo: "+b.title+"§a.");
                }
                saveData();
                BossRecord rec=bossRecords.get(dead.getUniqueId());
                if(rec!=null && rec.lair) regions.defeated(b);
                if(b==BossType.DRAGAO && dead.getWorld().getEnvironment()==World.Environment.THE_END) regions.openEnd(dead.getWorld());
                releaseBoss(dead.getUniqueId());
                Bukkit.broadcastMessage("§6§lRPGiga §e"+b.title+" foi derrotado! Reliquia especial recebida.");
            }
            return;
        }
        Player killer=dead.getKiller();
        if(killer!=null && !(dead instanceof Player)) giveXp(killer,mobs.kindOf(dead)!=null?25:10);
    }
    private void giveXp(Player p,int amount) {
        PlayerData d=getData(p); if(d.type==null) return;
        d.xp+=amount;
        while(d.xp>=xpNeeded(d.level)) {d.xp-=xpNeeded(d.level);d.level++;d.mana=maxMana(p);p.sendMessage("§6§lRPGiga §aNivel aumentado! Agora voce e nivel "+d.level+".");}
        playersDirty=true;
    }

    ItemStack createRelic(BossType b) {
        ItemStack it=new ItemStack(b.relic); ItemMeta meta=it.getItemMeta();
        meta.setDisplayName("§d"+b.relicName);
        meta.setLore(List.of("§7Relíquia de "+b.title,"§7Classe: "+b.target.display,"§eOferenda do Altar da Evolução."));
        meta.getPersistentDataContainer().set(relicKey,PersistentDataType.STRING,b.id);
        setCustomModel(meta,"relic/"+b.id);
        meta.addEnchant(Enchantment.UNBREAKING,1,true); it.setItemMeta(meta); return it;
    }
    private void explainEvolution(Player p) {
        PlayerData d=getData(p);
        if(d.type==null){p.sendMessage("§cEscolha uma classe primeiro.");return;}
        if(d.evolved){p.sendMessage("§aSua classe já está evoluída.");return;}
        p.sendMessage("§d§lRPGiga §fPara evoluir, monte o §dAltar da Evolução§f: núcleo no centro e, em cinco pedestais a até 5 blocos:");
        for(ItemStack offering:Altar.offerings(this,d.type)) p.sendMessage(" §7• §f"+nameOf(offering));
        p.sendMessage("§7Receitas e passo a passo em §f/rpg§7.");
    }
    /** Fim do ritual do altar. */
    void completeEvolution(Player p) {
        PlayerData d=getData(p); d.evolving=false;
        if(d.type==null) return;
        d.evolved=true; d.mana=maxMana(p);
        p.showTitle(net.kyori.adventure.title.Title.title(net.kyori.adventure.text.Component.text("§d§lEVOLUÇÃO!"),net.kyori.adventure.text.Component.text("§f"+d.type.display+" §7foi aprimorado")));
        p.sendMessage("§6★ Nova habilidade suprema: §e"+Skills.Skill.of(d.type).getLast().title);
        applyPassive(p,d); skills.ensureItems(p); saveData();
    }

    private void bossSpecialAttack(LivingEntity boss,Player target,BossType type) {
        playAttack(boss,type);
        Location center=boss.getLocation();
        World world=center.getWorld();
        switch(type) {
            case DRAGAO -> {
                world.spawnParticle(Particle.DRAGON_BREATH,center.clone().add(0,2,0),260,4,1.5,4,0.08,1f);
                world.playSound(center,Sound.ENTITY_BLAZE_SHOOT,1.5f,0.55f);
                for(Entity entity:boss.getNearbyEntities(8,5,8)) if(entity instanceof Player victim) {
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
                    if(!add.getBlock().isPassable()) add=target.getLocation();
                    if(boss.getNearbyEntities(24,12,24).stream().filter(x->mobs.kindOf(x)==Mobs.Kind.MARUJO).count()>=6) break;
                    if(mobs.spawn(add,Mobs.Kind.MARUJO) instanceof Mob sailor) { sailor.setTarget(target); sailor.setPersistent(false); }
                    world.spawnParticle(Particle.SOUL,add.clone().add(0,1,0),20,0.3,0.6,0.3,0.03);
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

    private Location playerBossSpawn(Player p,BossType boss){
        Location eye=p.getLocation().clone();
        org.bukkit.util.Vector direction=eye.getDirection().setY(0);
        if(direction.lengthSquared()<0.001) direction=new org.bukkit.util.Vector(0,0,1);
        direction.normalize();
        Location candidate=eye.clone();
        double distance=3;
        if(boss==BossType.DRAGAO) {
            // O dragão é grande: nasce mais longe, mas sem atravessar paredes.
            var wall=p.getWorld().rayTraceBlocks(p.getEyeLocation(),direction,12,FluidCollisionMode.NEVER,true);
            distance=wall==null?9:Math.clamp(wall.getHitPosition().distance(p.getEyeLocation().toVector())-3,3,9);
        }
        candidate.add(direction.multiply(distance));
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

    private Map<BlockPos,Material> buildBossArena(Location center,BossType boss) {
        Map<BlockPos,Material> placed=new LinkedHashMap<>();
        World world=center.getWorld();
        if(world==null) return placed;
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
                placeArenaBlock(block.getBlock(),y==0?accent:trim,placed);
            }
        }
        int[][] corners={{-6,-6},{-6,6},{6,-6},{6,6}};
        for(int[] corner:corners) {
            int x=center.getBlockX()+corner[0], z=center.getBlockZ()+corner[1];
            for(int y=0;y<4;y++) {
                Location block=new Location(world,x,center.getBlockY()+y,z);
                placeArenaBlock(block.getBlock(),y==3?trim:accent,placed);
            }
            world.spawnParticle(Particle.END_ROD,new Location(world,x+0.5,center.getY()+4.2,z+0.5),12,0.25,0.3,0.25,0.01);
        }
        world.spawnParticle(Particle.PORTAL,center.clone().add(0,1,0),90,3.5,0.8,3.5,0.08);
        world.playSound(center,Sound.BLOCK_BEACON_ACTIVATE,0.8f,0.7f);
        return placed;
    }
    private void placeArenaBlock(Block block,Material material,Map<BlockPos,Material> placed) {
        if(!block.getType().isAir()) return;
        block.setType(material,false);
        placed.put(BlockPos.of(block),material);
    }
    private boolean isArenaBlock(Block block) { return arenaBlocks.get(BlockPos.of(block))==block.getType(); }

    // Blocos de arena são cenário: não rendem itens nem podem ser levados por pistões.
    @EventHandler(ignoreCancelled=true) public void onArenaBreak(BlockBreakEvent e) { if(isArenaBlock(e.getBlock())) e.setDropItems(false); }
    @EventHandler(ignoreCancelled=true) public void onArenaExplode(EntityExplodeEvent e) { e.blockList().removeIf(this::isArenaBlock); }
    @EventHandler(ignoreCancelled=true) public void onArenaExplode(BlockExplodeEvent e) { e.blockList().removeIf(this::isArenaBlock); }
    @EventHandler(ignoreCancelled=true) public void onArenaPush(BlockPistonExtendEvent e) { if(e.getBlocks().stream().anyMatch(this::isArenaBlock)) e.setCancelled(true); }
    @EventHandler(ignoreCancelled=true) public void onArenaPull(BlockPistonRetractEvent e) { if(e.getBlocks().stream().anyMatch(this::isArenaBlock)) e.setCancelled(true); }

    /** O chefe deixou de existir: esquece o registro e desfaz a arena. */
    private void releaseBoss(UUID id) {
        deactivateBoss(id);
        BossRecord rec=bossRecords.remove(id);
        if(rec==null) return;
        rec.arena.keySet().forEach(arenaBlocks::remove);
        saveBosses();
        if(!isEnabled()) return;
        // No próximo tick, pois este método pode rodar no meio da remoção da entidade.
        Bukkit.getScheduler().runTask(this,()->rec.arena.forEach((pos,material)->{
            World w=Bukkit.getWorld(pos.world());
            if(w==null) return;
            Block block=w.getBlockAt(pos.x(),pos.y(),pos.z());
            if(block.getType()==material) block.setType(Material.AIR);
        }));
    }
    private void deactivateBoss(UUID id) {
        ActiveBoss active=activeBosses.remove(id);
        if(active!=null) { active.task().cancel(); active.bar().removeAll(); }
    }
    private BossType bossTypeOf(Entity entity) {
        String id=entity.getPersistentDataContainer().get(bossKey,PersistentDataType.STRING);
        return id==null?null:BossType.parse(id);
    }
    /** Religa barra, ataques e modelo de um chefe que voltou a ser carregado. */
    private void resumeBoss(LivingEntity mob) {
        BossType type=bossTypeOf(mob);
        if(type!=null && mob.isValid() && !mob.isDead()) activateBoss(mob,type);
    }

    @EventHandler public void onEntitiesLoad(EntitiesLoadEvent e) {
        World world=e.getWorld(); int cx=e.getChunk().getX(), cz=e.getChunk().getZ();
        List<LivingEntity> found=new ArrayList<>();
        for(Entity entity:e.getEntities()) if(entity instanceof LivingEntity mob && bossTypeOf(mob)!=null) found.add(mob);
        boolean expected=bossRecords.values().stream().anyMatch(rec->isInChunk(rec,world,cx,cz));
        if(found.isEmpty() && !expected) return;
        Bukkit.getScheduler().runTask(this,()->{
            for(LivingEntity mob:List.copyOf(found)) {
                BossRecord rec=bossRecords.get(mob.getUniqueId());
                if(rec!=null && !rec.old) continue;
                // Invocado antes de os chefes terem região: sai daqui e passa a dormir no lugar certo.
                BossType type=bossTypeOf(mob); found.remove(mob); mob.remove(); releaseBoss(mob.getUniqueId());
                Bukkit.broadcastMessage("§6§lRPGiga §e"+type.title+" voltou para a região dele: §f"+Regions.regionName(type)+"§e. Use a bússola para achar.");
            }
            found.forEach(this::resumeBoss);
            // Registro sem entidade (ex.: queda do servidor): libera o limite e a arena.
            for(UUID id:List.copyOf(bossRecords.keySet()))
                if(isInChunk(bossRecords.get(id),world,cx,cz) && world.isChunkLoaded(cx,cz) && Bukkit.getEntity(id)==null
                    && found.stream().noneMatch(mob->mob.getUniqueId().equals(id))) releaseBoss(id);
        });
    }
    private static boolean isInChunk(BossRecord rec,World world,int cx,int cz) {
        return world.getName().equals(rec.world) && (int)Math.floor(rec.x)>>4==cx && (int)Math.floor(rec.z)>>4==cz;
    }
    @EventHandler public void onEntityRemove(EntityRemoveEvent e) {
        UUID id=e.getEntity().getUniqueId();
        BossRecord rec=bossRecords.get(id);
        if(rec==null) return;
        if(e.getCause()==EntityRemoveEvent.Cause.UNLOAD) { rec.moveTo(e.getEntity().getLocation()); deactivateBoss(id); }
        else releaseBoss(id);
    }
    @EventHandler public void onBossPortal(EntityPortalEvent e) { if(bossTypeOf(e.getEntity())!=null) e.setCancelled(true); }

    // ---- sono dos chefes

    static final int WAKE=35, REST=200;
    /** Recupera 0,5% da vida a cada 10 segundos: mais de meia hora para encher. */
    private void recover(LivingEntity mob,BossRecord rec) {
        long now=System.currentTimeMillis(), steps=(now-rec.checked)/10_000;
        if(steps<=0) return;
        rec.checked+=steps*10_000;
        if(mob.getHealth()<mob.getMaxHealth()) mob.setHealth(Math.min(mob.getMaxHealth(),mob.getHealth()+mob.getMaxHealth()*0.005*steps));
    }
    private void sleep(LivingEntity mob,BossType b,BossRecord rec) {
        rec.asleep=true; rec.checked=System.currentTimeMillis();
        Location home=new Location(mob.getWorld(),rec.homeX,rec.homeY,rec.homeZ,mob.getYaw(),0);
        if(mob.getLocation().distanceSquared(home)>1) mob.teleport(home);
        rec.moveTo(home); pose(mob,b,true); saveBosses();
    }
    /** Corpo parado ou ativo, conforme o estado. A animação depende do modelo já estar aplicado. */
    private void pose(LivingEntity mob,BossType b,boolean asleep) {
        mob.setGlowing(!asleep); mob.setCustomNameVisible(!asleep);
        if(mob instanceof Mob creature) { if(asleep) creature.setTarget(null); creature.setAI(!asleep); }
        if(modelEngine!=null) try { modelEngine.loop(mob,b.model,"dormir",asleep); } catch(ReflectiveOperationException ex) { getLogger().warning("Falha na pose de "+b.model+": "+(ex.getCause()!=null?ex.getCause():ex)); }
    }
    private void wake(LivingEntity mob,BossType b,BossRecord rec) {
        recover(mob,rec); rec.asleep=false; pose(mob,b,false); saveBosses();
        World w=mob.getWorld(); Location at=mob.getLocation();
        w.playSound(at,b==BossType.DRAGAO?Sound.ENTITY_ENDER_DRAGON_GROWL:b==BossType.FEITICEIRO?Sound.ENTITY_EVOKER_PREPARE_SUMMON:b==BossType.PIRATA?Sound.ENTITY_WITHER_SKELETON_AMBIENT:Sound.ENTITY_RAVAGER_ROAR,3f,0.7f);
        w.spawnParticle(Particle.CLOUD,at.clone().add(0,0.4,0),40,1.5,0.3,1.5,0.05);
        for(Player p:w.getPlayers()) if(p.getLocation().distanceSquared(at)<60*60) p.showTitle(net.kyori.adventure.title.Title.title(net.kyori.adventure.text.Component.text("§c§l"+b.title),net.kyori.adventure.text.Component.text("§7acordou!")));
    }
    /** Levar dano de longe também acorda. */
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void onSleepingHit(EntityDamageEvent e) {
        BossRecord rec=bossRecords.get(e.getEntity().getUniqueId());
        if(rec!=null && rec.asleep && e.getEntity() instanceof LivingEntity mob) wake(mob,rec.type,rec);
    }
    /** Chefe criado pela região: quieto, sem arena nem anúncio. */
    void spawnSleeping(Location at,BossType b) { spawnBoss(at,b,true); }

    private void activateBoss(LivingEntity mob,BossType b) {
        UUID id=mob.getUniqueId();
        deactivateBoss(id);
        BossRecord rec=bossRecords.computeIfAbsent(id,key->{ BossRecord made=new BossRecord(b); made.setHome(mob.getLocation()); return made; });
        rec.moveTo(mob.getLocation());
        recover(mob,rec); pose(mob,b,rec.asleep);
        BossBar bar=Bukkit.createBossBar("§c"+b.title,BarColor.PURPLE,BarStyle.SEGMENTED_10);
        BukkitTask task=new BukkitRunnable() {
            private int runs;
            private boolean modelReady=modelEngine==null;
            private Chunk held;
            /** Acordado, o chefe mantém o próprio chunk ativo: só dorme a 200 blocos, além da área carregada pelo jogador. */
            private void hold(Chunk chunk) {
                if(Objects.equals(chunk,held)) return;
                if(held!=null) held.removePluginChunkTicket(RPGiga.this);
                held=chunk; if(chunk!=null) chunk.addPluginChunkTicket(RPGiga.this);
            }
            @Override public synchronized void cancel() { super.cancel(); if(RPGiga.this.isEnabled()) hold(null); }
            @Override public void run() {
                if(!mob.isValid() || mob.isDead()){deactivateBoss(id);return;}
                runs++;
                if(bossRecords.get(id)!=rec){deactivateBoss(id);return;}
                rec.moveTo(mob.getLocation());
                // Os modelos são importados depois que o servidor liga, então tenta até conseguir.
                if(!modelReady && runs%2==1 && (modelReady=applyModel(mob,b,runs>60)) && rec.asleep) pose(mob,b,true);
                double nearest=mob.getWorld().getPlayers().stream().filter(pl->pl.getGameMode()!=GameMode.SPECTATOR && !pl.isDead()).mapToDouble(pl->pl.getLocation().distance(mob.getLocation())).min().orElse(Double.MAX_VALUE);
                if(rec.asleep) {
                    hold(null); recover(mob,rec);
                    if(runs%6==0) mob.getWorld().spawnParticle(Particle.SNEEZE,mob.getLocation().add(0,mob.getHeight()+0.4,0),2,0.3,0.1,0.3,0);
                    if(nearest>WAKE) { bar.removeAll(); return; }
                    wake(mob,b,rec);
                } else if(nearest>=REST) { hold(null); sleep(mob,b,rec); return; }
                else { hold(mob.getLocation().getChunk()); rec.checked=System.currentTimeMillis(); }
                bar.setProgress(Math.max(0,Math.min(1,mob.getHealth()/mob.getMaxHealth())));
                Player target=mob.getWorld().getPlayers().stream().filter(pl->pl.getGameMode()!=GameMode.SPECTATOR && !pl.isDead() && pl.getLocation().distanceSquared(mob.getLocation())<44*44).min(Comparator.comparingDouble(pl->pl.getLocation().distanceSquared(mob.getLocation()))).orElse(null);
                if(mob instanceof Mob creature && target!=null) creature.setTarget(target);
                if(target!=null && runs%10==0 && target.getLocation().distanceSquared(mob.getLocation())<24*24) bossSpecialAttack(mob,target,b);
                for(Player p:mob.getWorld().getPlayers()) {
                    if(p.getLocation().distanceSquared(mob.getLocation())<50*50) bar.addPlayer(p);
                    else bar.removePlayer(p);
                }
                for(Player p:bar.getPlayers()) if(!p.getWorld().equals(mob.getWorld())) bar.removePlayer(p);
            }
        }.runTaskTimer(this,1L,10L);
        activeBosses.put(id,new ActiveBoss(bar,task));
    }

    /** @return true quando não há mais o que tentar. */
    private boolean applyModel(LivingEntity mob,BossType b,boolean lastTry) {
        try {
            if(modelEngine.apply(mob,b.model,b==BossType.DRAGAO?Math.clamp(getConfig().getDouble("tamanho-do-dragao",1.5),0.5,3):1)) { getLogger().info("Modelo "+b.model+" aplicado ao chefe "+b.id+"."); return true; }
            if(lastTry && missingModels.add(b.model)) getLogger().warning("Modelo "+b.model+" nao encontrado em plugins/ModelEngine/blueprints; usando aparencia vanilla.");
            return lastTry;
        } catch(ReflectiveOperationException ex) {
            if(lastTry) getLogger().warning("Falha ao aplicar o modelo "+b.model+": "+(ex.getCause()!=null?ex.getCause():ex));
            return lastTry; // durante a importação o ModelEngine recusa; tenta de novo
        }
    }

    void spawnBoss(Location at,BossType b) { spawnBoss(at,b,false); }
    private void spawnBoss(Location at,BossType b,boolean asleep) {
        if(at==null || at.getWorld()==null) throw new IllegalStateException("Local de invocação inválido.");
        World world=at.getWorld();
        Location spawn=at.clone();
        world.getChunkAt(spawn).load();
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
        BossRecord created=new BossRecord(b); created.setHome(spawn); created.asleep=asleep; created.lair=asleep; bossRecords.put(mob.getUniqueId(),created);
        if(asleep) {
            activateBoss(mob,b); saveBosses();
            getLogger().info(b.title+" dormindo em "+world.getName()+" "+spawn.getBlockX()+","+spawn.getBlockY()+","+spawn.getBlockZ()+".");
            return;
        }
        Map<BlockPos,Material> arena=buildBossArena(spawn,b);
        activateBoss(mob,b);
        if(getConfig().getBoolean("arena-temporaria",true)) { bossRecords.get(mob.getUniqueId()).arena.putAll(arena); arenaBlocks.putAll(arena); }
        saveBosses();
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
        // Raised altar and a loot chest containing the compass of the matching boss.
        for(int dx=-2;dx<=2;dx++) for(int dz=-2;dz<=2;dz++)
            w.getBlockAt(bx+dx,by,bz+dz).setType(trim,false);
        w.getBlockAt(bx,by+1,bz).setType(Material.CHISELED_STONE_BRICKS,false);
        w.getBlockAt(bx,by+2,bz).setType(light,false);
        w.getBlockAt(bx+3,by,bz).setType(Material.CHEST,false);
        BlockState state=w.getBlockAt(bx+3,by,bz).getState();
        if(state instanceof org.bukkit.block.Chest chest) {
            chest.getBlockInventory().addItem(createTracker(boss,null),content.create(Content.Item.CRISTAL_MANA,3));
            chest.update(true,false);
        }
        w.spawnParticle(Particle.END_ROD,center.clone().add(0,2,0),24,2,0.4,2,0.02);
    }

    @EventHandler public void onJoin(PlayerJoinEvent e) {
        Player p=e.getPlayer();
        sendResourcePack(p);
        // Clientes que registram o canal antes de entrar não disparam onChannel a tempo.
        Bukkit.getScheduler().runTaskLater(this,()->sendCatalog(p),20L);
        PlayerData d=getData(p);
        syncRecipes(p);
        if(d.evolving) Bukkit.getScheduler().runTaskLater(this,()->{ if(p.isOnline() && !altar.isEvolving(p) && getData(p).evolving) completeEvolution(p); },40L);
        if(d.type==null){
            Bukkit.getScheduler().runTask(this,()->{
                if(p.isOnline() && getData(p).type==null){
                    p.sendMessage("§6§lRPGiga §eAntes de começar, escolha sua classe. Essa decisão é permanente!");
                    openClassMenu(p);
                }
            });
        } else { applyPassive(p,d); skills.ensureItems(p); }
    }
    @EventHandler public void onClassMenuClose(InventoryCloseEvent e){
        if(!(e.getPlayer() instanceof Player p)) return;
        if(!e.getView().getTitle().equals(CLASS_MENU_TITLE) || getData(p).type!=null) return;
        Bukkit.getScheduler().runTask(this,()->{
            // Só reabre se nada mais estiver aberto: reabrir por cima do próprio menu gera outro
            // evento de fechamento e um laço infinito que trava o servidor.
            InventoryType open=p.getOpenInventory().getType();
            if(p.isOnline() && getData(p).type==null && (open==InventoryType.CRAFTING || open==InventoryType.CREATIVE)) openClassMenu(p);
        });
    }
    @EventHandler public void onQuit(PlayerQuitEvent e) {saveData();}

    @Override public List<String> onTabComplete(CommandSender sender,Command command,String alias,String[] args) {
        if(args.length==1) return List.of("classe","status","habilidade","boss","arma","catalogo","evoluir");
        if(args.length==2 && args[0].equalsIgnoreCase("arma")) return java.util.stream.Stream.concat(java.util.stream.Stream.of("list"),Arrays.stream(Weapons.Type.values()).map(t->t.id)).filter(id->id.startsWith(args[1].toLowerCase(Locale.ROOT))).toList();
        if(args.length==3 && args[0].equalsIgnoreCase("arma")) return null;
        if(args.length==2 && args[0].toLowerCase(Locale.ROOT).startsWith("habilidade")) return List.of("1","2","3","4");
        if(args.length==2 && args[0].equalsIgnoreCase("boss")) return List.of("list","summon","compass");
        if(args.length==3 && args[0].equalsIgnoreCase("boss")) return Arrays.stream(BossType.values()).map(b->b.id).toList();
        return Collections.emptyList();
    }
}

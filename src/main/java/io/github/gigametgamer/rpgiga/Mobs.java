package io.github.gigametgamer.rpgiga;

import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.Block;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.*;
import org.bukkit.event.player.*;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.*;
import org.bukkit.util.Vector;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

/** Criaturas próprias do RPGiga: usam um mob do jogo como base e um modelo 3D por cima. */
final class Mobs implements Listener {
    enum Kind {
        MARUJO("marujo","Marujo Esquelético","marujo_esqueletico",EntityType.SKELETON,Content.Item.OSSO_AMALDICOADO,24,5,0.27,1,"Tripulação do Capitão Pirata. Ronda praias e mares à noite."),
        GUARDIAO("guardiao","Guardião de Musgo","guardiao_musgo",EntityType.HUSK,Content.Item.SEIVA_ANCESTRAL,45,8,0.2,1.2,"Lento e forte, protege a selva. O golpe arremessa."),
        DIABRETE("diabrete","Diabrete","demonio",EntityType.HUSK,Content.Item.BRASA_INFERNAL,18,4,0.34,0.75,"Pequeno e rápido, vive no Nether e põe fogo em quem toca."),
        APRENDIZ("aprendiz","Aprendiz Sombrio","aprendiz_sombrio",EntityType.SKELETON,Content.Item.POEIRA_ARCANA,22,4,0.25,1,"Discípulo do Feiticeiro. Dispara raios que deixam lento."),
        DRAGONETE("dragonete","Dragonete","dragonete",EntityType.PHANTOM,Content.Item.ESCAMA_DRACONICA,20,5,0,1,"Filhote de dragão que voa pelo End."),
        LOBO("lobo","Lobo das Cinzas","lobo_cinzas",EntityType.HUSK,Content.Item.PELE_CINZENTA,24,5,0.36,0.8,"Caça nas Terras Cinzentas, quase sempre em grupo."),
        FUNGO("fungo","Fungo Arcano","fungo_arcano",EntityType.PIG,Content.Item.POEIRA_ARCANA,12,0,0.25,1,"Pacífico. Passeia pelo Bosque Arcano.");
        final String id, title, model, description;
        final EntityType base;
        final Content.Item drop;
        final double health, damage, speed, scale;
        Kind(String id,String title,String model,EntityType base,Content.Item drop,double health,double damage,double speed,double scale,String description) {
            this.id=id; this.title=title; this.model=model; this.base=base; this.drop=drop; this.health=health; this.damage=damage; this.speed=speed; this.scale=scale; this.description=description;
        }
        /** O ModelEngine gratuito lê só 12 modelos, um deles interno: o Diabrete é o Demônio em miniatura. */
        double modelScale() { return this==DIABRETE?0.4:1; }
        static Kind parse(String id) { for(Kind k:values()) if(k.id.equals(id)) return k; return null; }
    }

    private final RPGiga plugin;
    private final NamespacedKey mobKey, eggKey;
    /** Criaturas carregadas que ainda esperam o modelo 3D, com as tentativas já feitas. */
    private final Map<UUID,Integer> waiting=new HashMap<>();
    private boolean spawning;

    Mobs(RPGiga plugin) {
        this.plugin=plugin; mobKey=new NamespacedKey(plugin,"mob_id"); eggKey=new NamespacedKey(plugin,"mob_egg");
        Bukkit.getScheduler().runTaskTimer(plugin,this::applyModels,10L,10L);
        for(World w:Bukkit.getWorlds()) for(LivingEntity mob:w.getLivingEntities()) if(kindOf(mob)!=null) waiting.put(mob.getUniqueId(),0);
    }
    Kind kindOf(Entity entity) { return entity==null?null:Kind.parse(entity.getPersistentDataContainer().get(mobKey,PersistentDataType.STRING)); }
    boolean isEgg(ItemStack stack) { return eggOf(stack)!=null; }
    private Kind eggOf(ItemStack stack) { return stack==null || !stack.hasItemMeta()?null:Kind.parse(stack.getItemMeta().getPersistentDataContainer().get(eggKey,PersistentDataType.STRING)); }

    private void applyModels() {
        waiting.entrySet().removeIf(entry->{
            if(!(Bukkit.getEntity(entry.getKey()) instanceof LivingEntity mob) || mob.isDead()) return true;
            entry.setValue(entry.getValue()+1);
            return plugin.applyMobModel(mob,kindOf(mob).model,kindOf(mob).modelScale(),entry.getValue()>120);
        });
    }

    ItemStack createEgg(Kind kind) {
        ItemStack stack=new ItemStack(Material.HUSK_SPAWN_EGG); ItemMeta meta=stack.getItemMeta();
        meta.setDisplayName("§fGerar "+kind.title); meta.setLore(List.of("§7"+kind.description));
        meta.getPersistentDataContainer().set(eggKey,PersistentDataType.STRING,kind.id);
        plugin.setCustomModel(meta,"mob/"+kind.id);
        stack.setItemMeta(meta); return stack;
    }
    @EventHandler public void onEgg(PlayerInteractEvent e) {
        Kind kind=eggOf(e.getItem());
        if(kind==null) return;
        e.setCancelled(true);
        if(e.getAction()!=Action.RIGHT_CLICK_BLOCK) return;
        Block at=e.getClickedBlock().getRelative(e.getBlockFace());
        spawn(at.getLocation().add(0.5,kind.base==EntityType.PHANTOM?1.5:0,0.5),kind);
        if(e.getPlayer().getGameMode()!=GameMode.CREATIVE) e.getItem().subtract();
    }
    @EventHandler public void onEggOnMob(PlayerInteractEntityEvent e) { if(isEgg(e.getPlayer().getInventory().getItem(e.getHand()))) e.setCancelled(true); }

    LivingEntity spawn(Location at,Kind kind) {
        LivingEntity mob;
        spawning=true;
        try { mob=(LivingEntity)at.getWorld().spawnEntity(at,kind.base,CreatureSpawnEvent.SpawnReason.CUSTOM); } finally { spawning=false; }
        mob.getPersistentDataContainer().set(mobKey,PersistentDataType.STRING,kind.id);
        mob.setCustomName("§f"+kind.title); mob.setCustomNameVisible(false);
        set(mob,Attribute.MAX_HEALTH,kind.health); mob.setHealth(kind.health);
        if(kind.damage>0) set(mob,Attribute.ATTACK_DAMAGE,kind.damage);
        if(kind.speed>0) set(mob,Attribute.MOVEMENT_SPEED,kind.speed);
        set(mob,Attribute.SCALE,kind.scale);
        if(mob instanceof Ageable ageable) ageable.setAdult();
        if(mob instanceof Zombie zombie) { zombie.setAdult(); zombie.setShouldBurnInDay(false); }
        if(mob instanceof AbstractSkeleton skeleton) skeleton.setShouldBurnInDay(false);
        if(mob instanceof Phantom phantom) { phantom.setSize(1); phantom.setShouldBurnInDay(false); set(mob,Attribute.ATTACK_DAMAGE,kind.damage); }
        mob.setCanPickupItems(false);
        EntityEquipment gear=mob.getEquipment();
        if(gear!=null) {
            gear.clear();
            // Marujo luta de sabre; aprendiz usa o arco como base dos raios.
            if(kind==Kind.MARUJO) gear.setItemInMainHand(new ItemStack(Material.IRON_SWORD));
            if(kind==Kind.APRENDIZ) gear.setItemInMainHand(new ItemStack(Material.BOW));
            gear.setItemInMainHandDropChance(0);
        }
        if(kind==Kind.MARUJO) set(mob,Attribute.ATTACK_DAMAGE,1);
        if(kind==Kind.DIABRETE) mob.addPotionEffect(new PotionEffect(PotionEffectType.FIRE_RESISTANCE,PotionEffect.INFINITE_DURATION,0,false,false));
        waiting.put(mob.getUniqueId(),0);
        return mob;
    }
    private static void set(LivingEntity mob,Attribute attribute,double value) { var found=mob.getAttribute(attribute); if(found!=null) found.setBaseValue(value); }

    // ---- aparição natural: troca parte dos mobs comuns, então o limite do servidor continua valendo

    @EventHandler(ignoreCancelled=true) public void onNaturalSpawn(CreatureSpawnEvent e) {
        if(spawning || e.getSpawnReason()!=CreatureSpawnEvent.SpawnReason.NATURAL || !plugin.getConfig().getBoolean("criaturas-novas",true)) return;
        Kind kind=pick(e.getEntity(),e.getLocation());
        if(kind==null) return;
        e.setCancelled(true);
        spawn(e.getLocation(),kind);
    }
    private Kind pick(LivingEntity mob,Location at) {
        String biome=at.getBlock().getBiome().getKey().toString();
        double roll=ThreadLocalRandom.current().nextDouble();
        boolean surface=at.getBlock().getLightFromSky()>0;
        if(mob instanceof Animals && !(mob instanceof WaterMob)) return biome.equals("rpgiga:bosque_arcano") && roll<0.4?Kind.FUNGO:null;
        if(mob.getType()==EntityType.ENDERMAN && at.getWorld().getEnvironment()==World.Environment.THE_END)
            return at.getX()*at.getX()+at.getZ()*at.getZ()>300*300 && roll<(biome.equals("rpgiga:ilhas_draconicas")?0.18:0.04)?Kind.DRAGONETE:null;
        boolean land=mob instanceof Zombie || mob instanceof AbstractSkeleton || mob instanceof Creeper || mob instanceof Spider;
        if(at.getWorld().getEnvironment()==World.Environment.NETHER)
            return (land || mob instanceof PigZombie || mob instanceof Piglin || mob instanceof MagmaCube) && roll<(biome.equals("rpgiga:abismo_mental")?0.4:0.06)?Kind.DIABRETE:null;
        if(!land || !surface || mob instanceof Drowned) return null;
        return switch(biome) {
            case "rpgiga:costa_naufragos" -> roll<0.5?Kind.MARUJO:null;
            case "rpgiga:selva_ancestral" -> roll<0.35?Kind.GUARDIAO:null;
            case "rpgiga:terras_cinzas","rpgiga:tundra_cristal" -> roll<0.4?Kind.LOBO:null;
            case "rpgiga:bosque_arcano" -> roll<0.25?Kind.APRENDIZ:null;
            case "minecraft:beach","minecraft:stony_shore" -> roll<0.3?Kind.MARUJO:null;
            case "minecraft:jungle","minecraft:bamboo_jungle","minecraft:sparse_jungle" -> roll<0.12?Kind.GUARDIAO:null;
            case "minecraft:dark_forest" -> roll<0.12?Kind.APRENDIZ:null;
            case "minecraft:savanna","minecraft:badlands","minecraft:desert" -> roll<0.05?Kind.LOBO:null;
            default -> null;
        };
    }

    // ---- comportamento

    @EventHandler public void onLoad(EntitiesLoadEvent e) { for(Entity entity:e.getEntities()) if(kindOf(entity)!=null) waiting.put(entity.getUniqueId(),0); }
    @EventHandler(ignoreCancelled=true) public void onTransform(EntityTransformEvent e) { if(kindOf(e.getEntity())!=null) e.setCancelled(true); }
    @EventHandler(ignoreCancelled=true) public void onBreed(EntityBreedEvent e) { if(kindOf(e.getMother())!=null || kindOf(e.getFather())!=null) e.setCancelled(true); }
    @EventHandler(ignoreCancelled=true) public void onLove(EntityEnterLoveModeEvent e) { if(kindOf(e.getEntity())!=null) e.setCancelled(true); }
    /** Criaturas do mod não brigam com os chefes nem entre si. */
    @EventHandler(ignoreCancelled=true) public void onTarget(EntityTargetEvent e) {
        if(e.getTarget()!=null && kindOf(e.getEntity())!=null && !(e.getTarget() instanceof Player)) e.setCancelled(true);
    }
    @EventHandler(ignoreCancelled=true) public void onShoot(EntityShootBowEvent e) {
        if(kindOf(e.getEntity())!=Kind.APRENDIZ || !(e.getProjectile() instanceof AbstractArrow arrow)) return;
        arrow.setPickupStatus(AbstractArrow.PickupStatus.DISALLOWED); arrow.setGravity(false); arrow.setVelocity(arrow.getVelocity().multiply(0.7));
        plugin.playMobAttack(e.getEntity(),Kind.APRENDIZ.model);
        e.getEntity().getWorld().playSound(e.getEntity().getLocation(),Sound.ENTITY_ILLUSIONER_CAST_SPELL,0.8f,1.4f);
        new org.bukkit.scheduler.BukkitRunnable() { int life; @Override public void run() {
            if(!arrow.isValid() || arrow.isInBlock() || ++life>60) { arrow.remove(); cancel(); return; }
            arrow.getWorld().spawnParticle(Particle.WITCH,arrow.getLocation(),4,0.05,0.05,0.05,0);
            arrow.getWorld().spawnParticle(Particle.DUST,arrow.getLocation(),3,0.08,0.08,0.08,0,new Particle.DustOptions(Color.fromRGB(0xa040ff),1.2f));
        }}.runTaskTimer(plugin,1L,1L);
    }
    @EventHandler(priority=EventPriority.HIGH,ignoreCancelled=true) public void onHit(EntityDamageByEntityEvent e) {
        Entity source=e.getDamager() instanceof Projectile shot && shot.getShooter() instanceof Entity shooter?shooter:e.getDamager();
        Kind kind=kindOf(source);
        if(kind==null) return;
        if(kind!=Kind.APRENDIZ) plugin.playMobAttack(source,kind.model);
        if(!(e.getEntity() instanceof LivingEntity victim)) return;
        switch(kind) {
            case DIABRETE -> victim.setFireTicks(Math.max(victim.getFireTicks(),60));
            case APRENDIZ -> victim.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS,50,0));
            case GUARDIAO -> Bukkit.getScheduler().runTask(plugin,()->{
                Vector push=victim.getLocation().toVector().subtract(source.getLocation().toVector()).setY(0);
                if(victim.isValid() && push.lengthSquared()>0.01) victim.setVelocity(push.normalize().multiply(0.9).setY(0.5));
            });
            default -> {}
        }
    }
    @EventHandler public void onDeath(EntityDeathEvent e) {
        Kind kind=kindOf(e.getEntity());
        if(kind==null) return;
        e.getDrops().clear();
        var random=ThreadLocalRandom.current();
        int looting=e.getEntity().getKiller()==null?0:e.getEntity().getKiller().getInventory().getItemInMainHand().getEnchantmentLevel(org.bukkit.enchantments.Enchantment.LOOTING);
        int amount=(random.nextDouble()<0.65?1:0)+random.nextInt(1+looting);
        if(amount>0) e.getDrops().add(plugin.content().create(kind.drop,amount));
    }
}

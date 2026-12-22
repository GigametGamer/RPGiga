package io.github.gigametgamer.rpgiga;

import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.*;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

/** Armas lendárias: cada chefe pode derrubar uma das suas duas. */
final class Weapons implements Listener {
    enum Type {
        ESPADA_DRAGAO("dragao","Espada do Dragão","§c",Material.NETHERITE_SWORD,11,1.6,8,20,"Sopro do Dragão","Cone de fogo à sua frente."),
        ARCO_DRAGAO("dragao","Arco do Dragão","§c",Material.BOW,0,0,0,0,"Flecha Flamejante","Flechas explodem em chamas."),
        CLAVA_CICLOPE("ciclope","Clava do Ciclope","§b",Material.NETHERITE_AXE,14,0.8,10,20,"Impacto Sísmico","Lança os inimigos próximos ao ar."),
        MARTELO_CICLOPE("ciclope","Martelo do Ciclope","§b",Material.MACE,12,0.7,12,25,"Golpe Trovejante","Raios atordoam quem estiver perto."),
        SABRE_CAPITAO("pirata","Sabre do Capitão","§6",Material.NETHERITE_SWORD,10,1.9,6,15,"Investida","Avança cortando quem estiver no caminho."),
        PISTOLA_CAPITAO("pirata","Pistola do Capitão","§6",Material.CARROT_ON_A_STICK,4,1.6,3,5,"Tiro Certeiro","Disparo de longo alcance."),
        CAJADO_DEMONIO("demonio","Cajado do Demônio","§d",Material.CARROT_ON_A_STICK,6,1.4,7,20,"Terror Mental","Raio que cega e enfraquece."),
        FOICE_DEMONIO("demonio","Foice do Demônio","§d",Material.NETHERITE_SWORD,12,1.2,9,20,"Ceifar Almas","Corte giratório. Golpes roubam vida."),
        CAJADO_FEITICEIRO("feiticeiro","Cajado do Feiticeiro","§b",Material.CARROT_ON_A_STICK,6,1.4,6,20,"Orbe Arcano","Orbe que persegue e explode."),
        LIVRO_FEITICEIRO("feiticeiro","Livro do Feiticeiro","§b",Material.CARROT_ON_A_STICK,3,1.6,12,30,"Tempestade Rúnica","Raios em até 5 inimigos próximos.");

        final String id=name().toLowerCase(Locale.ROOT), boss, title, color, skill, description;
        final Material base;
        final double damage, speed;
        final int cooldown, mana;
        Type(String boss,String title,String color,Material base,double damage,double speed,int cooldown,int mana,String skill,String description) {
            this.boss=boss; this.title=title; this.color=color; this.base=base; this.damage=damage; this.speed=speed;
            this.cooldown=cooldown; this.mana=mana; this.skill=skill; this.description=description;
        }
        static Type parse(String id) {
            for(Type t:values()) if(t.id.equalsIgnoreCase(id)) return t;
            return null;
        }
    }

    private static final double LIFESTEAL=0.15;
    private final RPGiga plugin;
    private final NamespacedKey weaponKey;
    private final NamespacedKey arrowKey;
    private final NamespacedKey weakArrowKey;
    /** Ligado enquanto uma habilidade causa dano, para não confundir com golpe de arma. */
    private static boolean abilityDamage;
    private final Map<UUID,Map<Type,Long>> cooldowns=new HashMap<>();

    Weapons(RPGiga plugin) {
        this.plugin=plugin;
        weaponKey=new NamespacedKey(plugin,"weapon");
        arrowKey=new NamespacedKey(plugin,"dragon_arrow");
        weakArrowKey=new NamespacedKey(plugin,"weak_arrow");
    }

    ItemStack create(Type type) {
        ItemStack item=new ItemStack(type.base);
        ItemMeta meta=item.getItemMeta();
        meta.setDisplayName(type.color+"§l"+type.title);
        List<String> lore=new ArrayList<>(List.of(type.color+"(Lendária)"," ","§eHabilidade: §f"+type.skill,"§7"+type.description));
        if(type.cooldown>0) lore.add("§8Botão direito • "+type.mana+" de mana • "+type.cooldown+"s");
        lore.add(" "); lore.add("§eClasse dominante: §f"+plugin.weaponClass(type).display); lore.add("§8Outras classes: metade do dano, sem efeitos");
        meta.setLore(lore);
        meta.setUnbreakable(true);
        meta.addItemFlags(ItemFlag.HIDE_UNBREAKABLE);
        meta.getPersistentDataContainer().set(weaponKey,PersistentDataType.STRING,type.id);
        if(type.damage>0) {
            // O jogador já tem 1 de dano e 4 de velocidade sem arma.
            meta.addAttributeModifier(Attribute.ATTACK_DAMAGE,new AttributeModifier(new NamespacedKey(plugin,"weapon_damage"),type.damage-1,AttributeModifier.Operation.ADD_NUMBER,EquipmentSlotGroup.MAINHAND));
            meta.addAttributeModifier(Attribute.ATTACK_SPEED,new AttributeModifier(new NamespacedKey(plugin,"weapon_speed"),type.speed-4,AttributeModifier.Operation.ADD_NUMBER,EquipmentSlotGroup.MAINHAND));
        }
        plugin.setCustomModel(meta,"weapon/"+type.id);
        item.setItemMeta(meta);
        return item;
    }

    Type typeOf(ItemStack item) {
        if(item==null || !item.hasItemMeta()) return null;
        String id=item.getItemMeta().getPersistentDataContainer().get(weaponKey,PersistentDataType.STRING);
        return id==null?null:Type.parse(id);
    }

    /** Sorteia uma das armas do chefe, ou null se não houver queda desta vez. */
    ItemStack rollDrop(String bossId) {
        ThreadLocalRandom random=ThreadLocalRandom.current();
        if(random.nextDouble(100)>=plugin.getConfig().getDouble("chance-de-arma",50)) return null;
        List<Type> options=Arrays.stream(Type.values()).filter(t->t.boss.equals(bossId)).toList();
        return options.isEmpty()?null:create(options.get(random.nextInt(options.size())));
    }

    @EventHandler public void onUse(PlayerInteractEvent e) {
        if(e.getHand()!=EquipmentSlot.HAND) return;
        if(e.getAction()!=Action.RIGHT_CLICK_AIR && e.getAction()!=Action.RIGHT_CLICK_BLOCK) return;
        Type type=typeOf(e.getItem());
        if(type==null || type.cooldown==0) return;
        Player p=e.getPlayer();
        // Baús, portas etc. continuam abrindo normalmente.
        if(e.getClickedBlock()!=null && e.getClickedBlock().getType().isInteractable() && !p.isSneaking()) return;
        e.setCancelled(true);
        if(!dominates(p,type)) { plugin.hud().say(p,"§cSó "+plugin.weaponClass(type).display+" domina "+type.title); return; }
        Map<Type,Long> mine=cooldowns.computeIfAbsent(p.getUniqueId(),id->new EnumMap<>(Type.class));
        long now=System.currentTimeMillis(), ready=mine.getOrDefault(type,0L);
        if(now<ready) { plugin.hud().say(p,"§c"+type.skill+": "+((ready-now+999)/1000)+"s"); return; }
        if(!plugin.spendMana(p,type.mana)) { plugin.hud().say(p,"§cMana insuficiente ("+type.mana+")"); return; }
        mine.put(type,now+type.cooldown*1000L);
        p.swingMainHand();
        cast(p,type);
    }
    @EventHandler public void onQuit(PlayerQuitEvent e) { cooldowns.remove(e.getPlayer().getUniqueId()); }

    private void cast(Player p,Type type) {
        World w=p.getWorld(); Location eye=p.getEyeLocation(), at=p.getLocation(); Vector look=eye.getDirection();
        switch(type) {
            case ESPADA_DRAGAO -> {
                w.playSound(at,Sound.ENTITY_ENDER_DRAGON_SHOOT,1f,0.8f);
                for(double d=1;d<=7;d+=0.5) w.spawnParticle(Particle.FLAME,eye.clone().add(look.clone().multiply(d)),8,d*0.13,d*0.1,d*0.13,0.02);
                for(LivingEntity t:near(p,at,7)) {
                    Vector to=t.getLocation().add(0,t.getHeight()/2,0).toVector().subtract(eye.toVector());
                    if(to.lengthSquared()>4 && to.normalize().dot(look)<0.7) continue;
                    hurt(t,8,p); t.setFireTicks(100);
                }
            }
            case CLAVA_CICLOPE -> {
                w.playSound(at,Sound.ENTITY_GENERIC_EXPLODE,1f,0.6f);
                w.spawnParticle(Particle.BLOCK,at,120,2.5,0.2,2.5,Material.DEEPSLATE.createBlockData());
                for(LivingEntity t:near(p,at,5)) { hurt(t,9,p); push(t,at,0.5,0.9); }
            }
            case MARTELO_CICLOPE -> {
                w.playSound(at,Sound.ITEM_MACE_SMASH_GROUND_HEAVY,1.2f,0.8f);
                w.spawnParticle(Particle.ELECTRIC_SPARK,at.clone().add(0,0.5,0),120,3,0.4,3,0.2);
                for(LivingEntity t:near(p,at,6)) {
                    w.strikeLightningEffect(t.getLocation()); hurt(t,10,p);
                    t.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS,50,5));
                }
            }
            case SABRE_CAPITAO -> {
                w.playSound(at,Sound.ENTITY_PLAYER_ATTACK_SWEEP,1.2f,0.8f);
                p.setVelocity(look.clone().setY(0).normalize().multiply(1.6).setY(0.25));
                Set<UUID> hit=new HashSet<>();
                repeat(8,()->{
                    if(!p.isOnline() || p.isDead()) return false;
                    p.getWorld().spawnParticle(Particle.SWEEP_ATTACK,p.getLocation().add(0,1,0),1);
                    for(LivingEntity t:near(p,p.getLocation(),2.5)) if(hit.add(t.getUniqueId())) hurt(t,8,p);
                    return true;
                });
            }
            case PISTOLA_CAPITAO -> {
                w.playSound(at,Sound.ENTITY_FIREWORK_ROCKET_LARGE_BLAST,1.3f,0.7f);
                w.spawnParticle(Particle.LARGE_SMOKE,eye.clone().add(look),12,0.1,0.1,0.1,0.02);
                Aim aim=aim(p,32,Particle.CRIT);
                if(aim.target!=null) hurt(aim.target,14,p);
            }
            case CAJADO_DEMONIO -> {
                w.playSound(at,Sound.ENTITY_EVOKER_CAST_SPELL,1f,0.6f);
                Aim aim=aim(p,20,Particle.WITCH);
                w.spawnParticle(Particle.REVERSE_PORTAL,aim.end,60,0.8,0.8,0.8,0.1);
                for(LivingEntity t:near(p,aim.end,3)) {
                    hurt(t,9,p);
                    t.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS,80,0));
                    t.addPotionEffect(new PotionEffect(PotionEffectType.WEAKNESS,100,1));
                }
            }
            case FOICE_DEMONIO -> {
                w.playSound(at,Sound.ENTITY_WITHER_SHOOT,0.7f,1.3f);
                for(int i=0;i<36;i++) w.spawnParticle(Particle.SOUL,at.clone().add(Math.cos(i*Math.PI/18)*4,1,Math.sin(i*Math.PI/18)*4),1,0,0,0,0.02);
                for(LivingEntity t:near(p,at,4.5)) hurt(t,10,p);
            }
            case CAJADO_FEITICEIRO -> {
                w.playSound(at,Sound.ENTITY_ILLUSIONER_CAST_SPELL,1f,1.2f);
                Location orb=eye.clone().add(look); Vector direction=look.clone();
                repeat(40,()->{
                    LivingEntity target=near(p,orb,6).stream().min(Comparator.comparingDouble(t->t.getLocation().distanceSquared(orb))).orElse(null);
                    if(target!=null) direction.add(target.getLocation().add(0,target.getHeight()/2,0).toVector().subtract(orb.toVector()).normalize().multiply(0.35)).normalize();
                    RayTraceResult wall=w.rayTraceBlocks(orb,direction,0.8,FluidCollisionMode.NEVER,true);
                    orb.add(direction.clone().multiply(0.8));
                    w.spawnParticle(Particle.END_ROD,orb,6,0.1,0.1,0.1,0.02);
                    if(wall==null && near(p,orb,1.3).isEmpty()) return true;
                    w.spawnParticle(Particle.EXPLOSION,orb,2); w.playSound(orb,Sound.ENTITY_FIREWORK_ROCKET_TWINKLE,1.2f,0.8f);
                    for(LivingEntity t:near(p,orb,3)) hurt(t,11,p);
                    return false;
                });
            }
            case LIVRO_FEITICEIRO -> {
                w.playSound(at,Sound.BLOCK_ENCHANTMENT_TABLE_USE,1.4f,0.7f);
                w.spawnParticle(Particle.ENCHANT,at.clone().add(0,1.5,0),150,3,1,3,0.5);
                near(p,at,10).stream().sorted(Comparator.comparingDouble(t->t.getLocation().distanceSquared(at))).limit(5).forEach(t->{
                    w.strikeLightningEffect(t.getLocation()); hurt(t,9,p);
                    t.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS,80,1));
                });
            }
            case ARCO_DRAGAO -> {}
        }
    }

    @EventHandler(ignoreCancelled=true) public void onShoot(EntityShootBowEvent e) {
        if(typeOf(e.getBow())!=Type.ARCO_DRAGAO || !(e.getProjectile() instanceof AbstractArrow arrow)) return;
        if(e.getEntity() instanceof Player p && !dominates(p,Type.ARCO_DRAGAO)) { arrow.getPersistentDataContainer().set(weakArrowKey,PersistentDataType.BYTE,(byte)1); return; }
        arrow.getPersistentDataContainer().set(arrowKey,PersistentDataType.BYTE,(byte)1);
        arrow.setFireTicks(200);
    }
    @EventHandler public void onArrowHit(ProjectileHitEvent e) {
        if(!e.getEntity().getPersistentDataContainer().has(arrowKey,PersistentDataType.BYTE)) return;
        if(!(e.getEntity().getShooter() instanceof Player p)) return;
        e.getEntity().getPersistentDataContainer().remove(arrowKey);
        Location at=e.getEntity().getLocation(); World w=at.getWorld();
        w.spawnParticle(Particle.FLAME,at,60,1,1,1,0.08); w.playSound(at,Sound.ENTITY_BLAZE_SHOOT,1f,0.7f);
        // O alvo direto já recebe o dano da própria flecha.
        for(LivingEntity t:near(p,at,3)) { t.setFireTicks(100); if(!t.equals(e.getHitEntity())) hurt(t,6,p); }
    }
    private boolean dominates(Player p,Type type) { return plugin.getData(p).type==plugin.weaponClass(type); }
    /** Fora da classe dominante, a arma dá metade do dano total (depois do bônus de classe, em onDamage). */
    @EventHandler(priority=EventPriority.HIGH,ignoreCancelled=true) public void onWeakHit(EntityDamageByEntityEvent e) {
        boolean weak;
        if(e.getDamager() instanceof Player p) {
            Type type=abilityDamage?null:typeOf(p.getInventory().getItemInMainHand());
            weak=type!=null && !dominates(p,type);
        } else weak=e.getDamager().getPersistentDataContainer().has(weakArrowKey,PersistentDataType.BYTE);
        if(weak) e.setDamage(e.getDamage()/2);
    }
    static void hurt(LivingEntity target,double amount,Player source) {
        boolean before=abilityDamage; abilityDamage=true;
        try { target.damage(amount,source); } finally { abilityDamage=before; }
    }

    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void onLifesteal(EntityDamageByEntityEvent e) {
        if(!(e.getDamager() instanceof Player p) || p.isDead() || typeOf(p.getInventory().getItemInMainHand())!=Type.FOICE_DEMONIO || !dominates(p,Type.FOICE_DEMONIO)) return;
        p.heal(e.getFinalDamage()*LIFESTEAL,EntityRegainHealthEvent.RegainReason.CUSTOM);
    }

    static List<LivingEntity> near(Player p,Location center,double radius) {
        List<LivingEntity> found=new ArrayList<>();
        for(LivingEntity t:center.getWorld().getNearbyLivingEntities(center,radius)) if(canHit(p,t)) found.add(t);
        return found;
    }
    static boolean canHit(Player p,LivingEntity t) {
        if(t.equals(p) || t.isDead() || t.isInvulnerable() || t instanceof ArmorStand) return false;
        if(t instanceof Tameable pet && p.getUniqueId().equals(pet.getOwnerUniqueId())) return false;
        return !(t instanceof Player other) || (p.getWorld().getPVP() && other.getGameMode()!=GameMode.CREATIVE && other.getGameMode()!=GameMode.SPECTATOR);
    }
    static void push(LivingEntity t,Location from,double out,double up) {
        Vector v=t.getLocation().toVector().subtract(from.toVector()).setY(0);
        if(v.lengthSquared()>0.01) v.normalize().multiply(out);
        t.setVelocity(v.setY(up));
    }
    record Aim(LivingEntity target,Location end) {}
    Aim aim(Player p,double range,Particle trail) { return aim(p,range,trail,t->canHit(p,t)); }
    static Aim aim(Player p,double range,Particle trail,java.util.function.Predicate<LivingEntity> valid) {
        Location eye=p.getEyeLocation(); Vector look=eye.getDirection(); World w=p.getWorld();
        RayTraceResult hit=w.rayTrace(eye,look,range,FluidCollisionMode.NEVER,true,0.4,x->x instanceof LivingEntity t && valid.test(t));
        double length=hit==null?range:hit.getHitPosition().distance(eye.toVector());
        for(double d=1;d<length;d+=0.5) w.spawnParticle(trail,eye.clone().add(look.clone().multiply(d)),2,0.03,0.03,0.03,0);
        return new Aim(hit!=null && hit.getHitEntity() instanceof LivingEntity t?t:null,eye.clone().add(look.clone().multiply(length)));
    }
    /** Repete a cada tick até o limite ou até a ação devolver false. */
    void repeat(int times,java.util.function.BooleanSupplier action) {
        new BukkitRunnable() {
            int left=times;
            @Override public void run() { if(left--<=0 || !action.getAsBoolean()) cancel(); }
        }.runTaskTimer(plugin,0L,1L);
    }
}

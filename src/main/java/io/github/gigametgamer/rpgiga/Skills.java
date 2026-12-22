package io.github.gigametgamer.rpgiga;

import io.github.gigametgamer.rpgiga.RPGiga.ClassType;
import io.github.gigametgamer.rpgiga.RPGiga.PlayerData;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.*;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.*;

/** Habilidades das classes. Cada uma é um item da barra, usado com o botão direito. */
final class Skills implements Listener {
    /** Mana e recarga são os valores sem evolução; evoluído, ambos caem um terço. */
    enum Skill {
        HARMONIA(ClassType.BARDO,"Harmonia",Material.NOTE_BLOCK,30,18,false,"Velocidade para você e regeneração aos aliados."),
        NOTA_CORTANTE(ClassType.BARDO,"Nota Cortante",Material.GOAT_HORN,15,5,false,"Onda sonora que atravessa os inimigos à frente."),
        CANCAO_DE_NINAR(ClassType.BARDO,"Canção de Ninar",Material.MUSIC_DISC_CAT,24,16,false,"Deixa os inimigos próximos lentos e fracos."),
        SINFONIA_HEROICA(ClassType.BARDO,"Sinfonia Heroica",Material.JUKEBOX,60,90,true,"Força, velocidade e proteção para todo o grupo."),

        POSTURA_GUARDIA(ClassType.CAVALEIRO,"Postura Guardiã",Material.IRON_CHESTPLATE,30,18,false,"Resistência e corações extras por um tempo."),
        INVESTIDA(ClassType.CAVALEIRO,"Investida de Escudo",Material.SHIELD,18,8,false,"Avança empurrando quem estiver no caminho."),
        PROVOCACAO(ClassType.CAVALEIRO,"Provocação",Material.BELL,21,15,false,"Monstros próximos passam a atacar você, que resiste."),
        JULGAMENTO(ClassType.CAVALEIRO,"Julgamento",Material.MACE,60,90,true,"Raios atingem todos os inimigos ao redor."),

        PASSOS_SOMBRIOS(ClassType.ASSASSINO,"Passos Sombrios",Material.IRON_SWORD,30,18,false,"Velocidade e invisibilidade por pouco tempo."),
        SALTO_SOMBRIO(ClassType.ASSASSINO,"Salto Sombrio",Material.ENDER_PEARL,18,9,false,"Aparece atrás do inimigo que está na mira."),
        ADAGAS_VENENOSAS(ClassType.ASSASSINO,"Adagas Venenosas",Material.SPIDER_EYE,18,7,false,"Leque de adagas que fere e envenena."),
        EXECUCAO(ClassType.ASSASSINO,"Execução",Material.NETHERITE_SWORD,60,60,true,"Golpe que dói mais em inimigos feridos."),

        CHAMA_ARCANA(ClassType.MAGO,"Chama Arcana",Material.BLAZE_ROD,30,18,false,"Dispara uma esfera mágica de fogo."),
        NOVA_GLACIAL(ClassType.MAGO,"Nova Glacial",Material.BLUE_ICE,21,10,false,"Explosão de gelo que congela ao redor."),
        PASSO_ARCANO(ClassType.MAGO,"Passo Arcano",Material.ENDER_EYE,15,7,false,"Teleporta até 10 blocos para a frente."),
        METEORO(ClassType.MAGO,"Meteoro",Material.MAGMA_BLOCK,60,90,true,"Faz cair um meteoro onde você mira."),

        PULSO_VITAL(ClassType.CURANDEIRO,"Pulso Vital",Material.GOLDEN_APPLE,30,18,false,"Cura você e os aliados próximos."),
        LUZ_SAGRADA(ClassType.CURANDEIRO,"Luz Sagrada",Material.GLOWSTONE_DUST,15,5,false,"Raio que cura um aliado ou fere um inimigo."),
        PURIFICACAO(ClassType.CURANDEIRO,"Purificação",Material.MILK_BUCKET,18,14,false,"Remove fogo e efeitos ruins do grupo."),
        SANTUARIO(ClassType.CURANDEIRO,"Santuário",Material.BEACON,60,90,true,"Área que cura o grupo e queima mortos-vivos.");

        final ClassType type;
        final String title, description;
        final Material icon;
        final boolean ultimate;
        private final int mana, cooldown;
        Skill(ClassType type,String title,Material icon,int mana,int cooldown,boolean ultimate,String description) {
            this.type=type; this.title=title; this.icon=icon; this.mana=mana; this.cooldown=cooldown; this.ultimate=ultimate; this.description=description;
        }
        int mana(PlayerData d) { return d.evolved?mana*2/3:mana; }
        int cooldown(PlayerData d) { return d.evolved?cooldown*2/3:cooldown; }
        static List<Skill> of(ClassType type) { return Arrays.stream(values()).filter(s->s.type==type).toList(); }
        static Skill parse(String id) {
            for(Skill s:values()) if(s.name().equals(id)) return s;
            // Itens da versão 1.4.0 guardavam o nome da classe.
            ClassType old=id==null?null:ClassType.parse(id);
            return old==null?null:of(old).get(0);
        }
    }

    private final RPGiga plugin;
    private final NamespacedKey skillKey;
    private final Map<UUID,Map<Skill,Long>> cooldowns=new HashMap<>();

    Skills(RPGiga plugin) { this.plugin=plugin; skillKey=new NamespacedKey(plugin,"class_skill"); }

    // ---- itens da barra

    static List<Skill> available(PlayerData d) {
        return d.type==null?List.of():Skill.of(d.type).stream().filter(s->d.evolved || !s.ultimate).toList();
    }
    static List<String> summary(ClassType type) {
        return Skill.of(type).stream().map(s->(s.ultimate?"§6★ ":"§d✦ ")+s.title+" §7"+s.description+(s.ultimate?" §8(ao evoluir)":"")).toList();
    }

    private ItemStack createItem(Skill s,PlayerData d) {
        // Item base sem receita; a aparência é a do ícone da habilidade.
        ItemStack stack=new ItemStack(Material.CARROT_ON_A_STICK); ItemMeta meta=stack.getItemMeta();
        meta.setDisplayName((s.ultimate?"§6§l★ ":"§d§l✦ ")+s.title);
        meta.setLore(List.of("§7"+s.description," ","§eBotão direito para usar","§8"+s.mana(d)+" de mana • "+s.cooldown(d)+"s"));
        meta.getPersistentDataContainer().set(skillKey,PersistentDataType.STRING,s.name());
        meta.setItemModel(s.icon.getKey()); plugin.setCustomModel(meta,"skill/"+s.name().toLowerCase(Locale.ROOT));
        meta.setUnbreakable(true); meta.setMaxStackSize(1);
        meta.setEnchantmentGlintOverride(s.ultimate);
        meta.addItemFlags(ItemFlag.HIDE_UNBREAKABLE);
        // Um grupo por habilidade, para cada item mostrar só a própria recarga.
        var cooldown=meta.getUseCooldown(); cooldown.setCooldownSeconds(0.05f);
        cooldown.setCooldownGroup(new NamespacedKey(plugin,"skill_"+s.name().toLowerCase(Locale.ROOT))); meta.setUseCooldown(cooldown);
        stack.setItemMeta(meta); return stack;
    }
    private Skill skillOf(ItemStack stack) {
        if(stack==null || !stack.hasItemMeta()) return null;
        return Skill.parse(stack.getItemMeta().getPersistentDataContainer().get(skillKey,PersistentDataType.STRING));
    }
    boolean isSkillItem(ItemStack stack) { return skillOf(stack)!=null; }

    /** Garante um item atualizado por habilidade, sem tirar do lugar onde o jogador os deixou. */
    void ensureItems(Player p) {
        PlayerData d=plugin.getData(p);
        List<Skill> missing=new ArrayList<>(plugin.getConfig().getBoolean("habilidade-na-barra",true)?available(d):List.of());
        PlayerInventory inv=p.getInventory();
        for(int slot=0;slot<inv.getSize();slot++) {
            Skill s=skillOf(inv.getItem(slot));
            if(s!=null) inv.setItem(slot,missing.remove(s)?createItem(s,d):null);
        }
        // De trás para frente: as habilidades ficam em ordem no fim da barra.
        for(Skill s:missing.reversed()) {
            int free=-1;
            for(int slot=8;slot>=0 && free<0;slot--) if(inv.getItem(slot)==null) free=slot;
            if(free<0) free=inv.firstEmpty();
            if(free<0) { p.sendMessage("§eInventário cheio: libere espaço e use §f/rpg habilidades §epara receber todas as habilidades."); break; }
            if(free>8) p.sendMessage("§eSua barra está cheia: §d"+s.title+" §efoi para a mochila.");
            inv.setItem(free,createItem(s,d));
        }
        long now=System.currentTimeMillis();
        for(Skill s:available(d)) p.setCooldown(createItem(s,d),(int)Math.max(0,(readyAt(p,s)-now)/50));
    }
    private long readyAt(Player p,Skill s) { return cooldowns.getOrDefault(p.getUniqueId(),Map.of()).getOrDefault(s,0L); }

    @EventHandler public void onUse(PlayerInteractEvent e) {
        if(e.getAction()!=Action.RIGHT_CLICK_AIR && e.getAction()!=Action.RIGHT_CLICK_BLOCK) return;
        Skill s=skillOf(e.getItem());
        if(s==null) return;
        // Baús, portas etc. continuam abrindo normalmente.
        if(e.getClickedBlock()!=null && e.getClickedBlock().getType().isInteractable() && !e.getPlayer().isSneaking()) return;
        e.setCancelled(true);
        use(e.getPlayer(),s);
    }
    @EventHandler(ignoreCancelled=true) public void onDrop(PlayerDropItemEvent e) {
        if(isSkillItem(e.getItemDrop().getItemStack())) e.setCancelled(true);
    }
    @EventHandler(ignoreCancelled=true) public void onFrame(PlayerInteractEntityEvent e) {
        if(e.getRightClicked() instanceof ItemFrame && isSkillItem(e.getPlayer().getInventory().getItem(e.getHand()))) e.setCancelled(true);
    }
    @EventHandler public void onDeath(PlayerDeathEvent e) { e.getDrops().removeIf(this::isSkillItem); }
    @EventHandler public void onRespawn(PlayerRespawnEvent e) {
        Bukkit.getScheduler().runTask(plugin,()->{ if(e.getPlayer().isOnline()) ensureItems(e.getPlayer()); });
    }
    /** Os itens podem mudar de lugar no inventário, mas não ir para baús. */
    @EventHandler(ignoreCancelled=true) public void onMove(InventoryClickEvent e) {
        InventoryType top=e.getView().getTopInventory().getType();
        if(top==InventoryType.CRAFTING || top==InventoryType.CREATIVE) return;
        PlayerInventory own=e.getWhoClicked().getInventory();
        ItemStack swapped=e.getClick()==ClickType.NUMBER_KEY?own.getItem(e.getHotbarButton()):e.getClick()==ClickType.SWAP_OFFHAND?own.getItemInOffHand():null;
        if(isSkillItem(e.getCurrentItem()) || isSkillItem(e.getCursor()) || isSkillItem(swapped)) e.setCancelled(true);
    }
    @EventHandler(ignoreCancelled=true) public void onDrag(InventoryDragEvent e) {
        InventoryType top=e.getView().getTopInventory().getType();
        if(top!=InventoryType.CRAFTING && top!=InventoryType.CREATIVE && isSkillItem(e.getOldCursor())) e.setCancelled(true);
    }

    // ---- uso

    void use(Player p,Skill s) {
        PlayerData d=plugin.getData(p);
        if(d.type!=s.type) { bar(p,"§cEssa habilidade é da classe "+s.type.display); return; }
        if(s.ultimate && !d.evolved) { bar(p,"§cEvolua sua classe para usar "+s.title); return; }
        long now=System.currentTimeMillis(), ready=readyAt(p,s);
        if(now<ready) { bar(p,"§c"+s.title+" recarrega em "+((ready-now+999)/1000)+"s"); return; }
        int cost=s.mana(d);
        if(d.mana<cost) { bar(p,"§cMana insuficiente: §f"+d.mana+"/"+cost); return; }
        // Sem alvo válido, nada é gasto.
        if(!cast(p,s,d.evolved)) { bar(p,"§e"+s.title+": nenhum alvo na mira"); return; }
        plugin.spendMana(p,cost); circle(p,s);
        cooldowns.computeIfAbsent(p.getUniqueId(),id->new EnumMap<>(Skill.class)).put(s,now+s.cooldown(d)*1000L);
        p.setCooldown(createItem(s,d),s.cooldown(d)*20);
        bar(p,"§d"+s.title+"!");
    }
    private void bar(Player p,String text) { plugin.hud().say(p,text); }
    /** Círculo mágico na cor da classe, com uma estrela para as supremas. */
    private void circle(Player p,Skill s) {
        Location at=p.getLocation().add(0,0.12,0); World w=p.getWorld(); var dust=new Particle.DustOptions(Altar.color(s.type),s.ultimate?1.5f:1.1f); double size=s.ultimate?2.6:1.5;
        for(int i=0;i<40;i++) { double a=i*Math.PI/20; w.spawnParticle(Particle.DUST,at.clone().add(Math.cos(a)*size,0,Math.sin(a)*size),1,0,0,0,0,dust); if(i%2==0) w.spawnParticle(Particle.DUST,at.clone().add(Math.cos(a)*size*0.6,0,Math.sin(a)*size*0.6),1,0,0,0,0,dust); }
        int points=s.ultimate?5:3, step=s.ultimate?2:1;
        for(int k=0;k<points;k++) for(int i=0;i<10;i++) { double a=k*2*Math.PI/points, b=(k+step)*2*Math.PI/points, t=i/10.0; w.spawnParticle(Particle.DUST,at.clone().add((Math.cos(a)*(1-t)+Math.cos(b)*t)*size,0,(Math.sin(a)*(1-t)+Math.sin(b)*t)*size),1,0,0,0,0,dust); }
        w.spawnParticle(Particle.ENCHANT,at.clone().add(0,1.4,0),s.ultimate?60:20,0.5,0.6,0.5,0.6);
        if(s.ultimate) w.playSound(at,Sound.BLOCK_BEACON_POWER_SELECT,1f,1.4f);
    }

    private static void effect(LivingEntity t,PotionEffectType type,int ticks,int level) { t.addPotionEffect(new PotionEffect(type,ticks,level)); }
    private static void heal(LivingEntity t,double amount) { if(!t.isDead()) t.heal(amount); }
    /** Por padrão as habilidades poupam outros jogadores; o config libera para PvP. */
    private boolean canHit(Player p,LivingEntity t) {
        return Weapons.canHit(p,t) && (!(t instanceof Player) || plugin.getConfig().getBoolean("habilidades-ferem-jogadores",false));
    }
    private List<LivingEntity> near(Player p,Location at,double radius) {
        return Weapons.near(p,at,radius).stream().filter(t->canHit(p,t)).toList();
    }
    private Weapons.Aim aim(Player p,double range) { return Weapons.aim(p,range,Particle.SMOKE,t->canHit(p,t)); }

    /** O próprio jogador e os outros jogadores vivos no raio. */
    private static List<Player> group(Player p,Location at,double radius) {
        List<Player> found=new ArrayList<>();
        for(Player ally:at.getWorld().getPlayers()) if(!ally.isDead() && ally.getGameMode()!=GameMode.SPECTATOR && ally.getLocation().distanceSquared(at)<=radius*radius) found.add(ally);
        return found;
    }
    private static void ring(Location at,Particle particle,double radius) {
        for(int i=0;i<48;i++) at.getWorld().spawnParticle(particle,at.clone().add(Math.cos(i*Math.PI/24)*radius,0.3,Math.sin(i*Math.PI/24)*radius),1,0,0.1,0,0);
    }
    private static boolean fits(Location at) {
        return at.getBlock().isPassable() && !at.getBlock().isLiquid() && at.clone().add(0,1,0).getBlock().isPassable();
    }
    private static void blink(Player p,Location to) {
        Location from=p.getLocation(); World w=from.getWorld();
        w.spawnParticle(Particle.PORTAL,from.clone().add(0,1,0),50,0.3,0.6,0.3,0.3);
        p.teleport(to); p.setFallDistance(0);
        w.spawnParticle(Particle.PORTAL,to.clone().add(0,1,0),50,0.3,0.6,0.3,0.3);
        w.playSound(to,Sound.ENTITY_ENDERMAN_TELEPORT,1f,1f);
    }

    /** @return false se a habilidade precisa de um alvo e não encontrou */
    private boolean cast(Player p,Skill s,boolean evolved) {
        World w=p.getWorld(); Location at=p.getLocation(), eye=p.getEyeLocation(); Vector look=eye.getDirection();
        int plus=evolved?1:0;
        switch(s) {
            case HARMONIA -> {
                for(Player ally:group(p,at,8)) if(ally!=p) effect(ally,PotionEffectType.REGENERATION,160,plus);
                effect(p,PotionEffectType.SPEED,200,1);
                w.spawnParticle(Particle.NOTE,at.clone().add(0,1.5,0),25,2,0.8,2,1); w.playSound(at,Sound.BLOCK_NOTE_BLOCK_HARP,1f,1f);
            }
            case NOTA_CORTANTE -> {
                w.playSound(at,Sound.BLOCK_NOTE_BLOCK_BASS,1.4f,1.6f);
                Set<UUID> hit=new HashSet<>();
                RayTraceResult wall=w.rayTraceBlocks(eye,look,14,FluidCollisionMode.NEVER,true);
                double reach=wall==null?14:wall.getHitPosition().distance(eye.toVector());
                for(double dist=1;dist<=reach;dist++) {
                    Location point=eye.clone().add(look.clone().multiply(dist));
                    w.spawnParticle(Particle.NOTE,point,3,0.3,0.3,0.3,1); w.spawnParticle(Particle.SONIC_BOOM,point,dist%4==1?1:0);
                    for(LivingEntity t:near(p,point,1.5)) if(hit.add(t.getUniqueId())) { Weapons.hurt(t,8,p); effect(t,PotionEffectType.SLOWNESS,40,0); }
                }
            }
            case CANCAO_DE_NINAR -> {
                w.playSound(at,Sound.BLOCK_NOTE_BLOCK_CHIME,1.2f,0.6f); ring(at,Particle.NOTE,7);
                for(LivingEntity t:near(p,at,7)) { effect(t,PotionEffectType.SLOWNESS,100,3); effect(t,PotionEffectType.WEAKNESS,100,1); }
            }
            case SINFONIA_HEROICA -> {
                w.playSound(at,Sound.UI_TOAST_CHALLENGE_COMPLETE,1f,1f); ring(at,Particle.NOTE,12);
                for(Player ally:group(p,at,12)) {
                    effect(ally,PotionEffectType.STRENGTH,300,1); effect(ally,PotionEffectType.SPEED,300,1); effect(ally,PotionEffectType.ABSORPTION,300,2);
                    w.spawnParticle(Particle.TOTEM_OF_UNDYING,ally.getLocation().add(0,1,0),30,0.4,0.8,0.4,0.2);
                }
            }
            case POSTURA_GUARDIA -> {
                effect(p,PotionEffectType.RESISTANCE,200,1+plus); effect(p,PotionEffectType.ABSORPTION,200,1);
                w.playSound(at,Sound.ITEM_ARMOR_EQUIP_NETHERITE,1f,0.8f); ring(at,Particle.ENCHANTED_HIT,1.2);
            }
            case INVESTIDA -> {
                w.playSound(at,Sound.ITEM_SHIELD_BLOCK,1f,0.7f);
                Vector flat=look.clone().setY(0);
                if(flat.lengthSquared()<0.01) flat=new Vector(-Math.sin(Math.toRadians(at.getYaw())),0,Math.cos(Math.toRadians(at.getYaw())));
                p.setVelocity(flat.normalize().multiply(1.5).setY(0.2));
                Set<UUID> hit=new HashSet<>();
                plugin.weapons().repeat(8,()->{
                    if(!p.isOnline() || p.isDead()) return false;
                    p.getWorld().spawnParticle(Particle.CLOUD,p.getLocation(),4,0.3,0.1,0.3,0.02);
                    for(LivingEntity t:near(p,p.getLocation(),2.3)) if(hit.add(t.getUniqueId())) { Weapons.hurt(t,7,p); Weapons.push(t,p.getLocation(),1.1,0.4); }
                    return true;
                });
            }
            case PROVOCACAO -> {
                w.playSound(at,Sound.ENTITY_RAVAGER_ROAR,1f,1.2f); ring(at,Particle.ANGRY_VILLAGER,3);
                for(LivingEntity t:near(p,at,12)) if(t instanceof Monster mob) { mob.setTarget(p); effect(mob,PotionEffectType.GLOWING,100,0); }
                effect(p,PotionEffectType.RESISTANCE,120,1+plus);
            }
            case JULGAMENTO -> {
                w.playSound(at,Sound.ITEM_TRIDENT_THUNDER,1.2f,0.9f); ring(at,Particle.ELECTRIC_SPARK,8); ring(at,Particle.END_ROD,5);
                for(LivingEntity t:near(p,at,8)) { w.strikeLightningEffect(t.getLocation()); Weapons.hurt(t,18,p); effect(t,PotionEffectType.SLOWNESS,60,2); }
            }
            case PASSOS_SOMBRIOS -> {
                effect(p,PotionEffectType.SPEED,180,1+plus); effect(p,PotionEffectType.INVISIBILITY,100,0);
                w.spawnParticle(Particle.LARGE_SMOKE,at.clone().add(0,1,0),40,0.4,0.8,0.4,0.02); w.playSound(at,Sound.ENTITY_PHANTOM_FLAP,0.8f,0.7f);
            }
            case SALTO_SOMBRIO -> {
                LivingEntity t=aim(p,16).target();
                if(t==null) return false;
                Location target=t.getLocation(); Vector back=target.getDirection().setY(0);
                if(back.lengthSquared()<0.01) back=look.clone().setY(0).multiply(-1);
                Location to=target.clone().subtract(back.normalize().multiply(t.getWidth()/2+1));
                if(!fits(to)) to=target.clone();
                to.setDirection(target.toVector().subtract(to.toVector()).lengthSquared()<0.01?look:target.toVector().subtract(to.toVector())); to.setPitch(0);
                blink(p,to); Weapons.hurt(t,8,p); effect(p,PotionEffectType.STRENGTH,60,0);
            }
            case ADAGAS_VENENOSAS -> {
                w.playSound(at,Sound.ENTITY_PLAYER_ATTACK_SWEEP,1f,1.5f);
                Vector side=look.clone().crossProduct(new Vector(0,1,0));
                for(double dist=1;dist<=7;dist+=0.5) for(int i=-2;i<=2;i++) w.spawnParticle(Particle.CRIT,eye.clone().add(look.clone().multiply(dist)).add(side.clone().multiply(i*dist*0.2)),1,0,0,0,0);
                for(LivingEntity t:near(p,at,7)) {
                    Vector to=t.getLocation().add(0,t.getHeight()/2,0).toVector().subtract(eye.toVector());
                    if((to.lengthSquared()>4 && to.clone().normalize().dot(look)<0.75) || !p.hasLineOfSight(t)) continue;
                    // Mortos-vivos são imunes a veneno, então recebem decomposição.
                    Weapons.hurt(t,6,p); effect(t,Tag.ENTITY_TYPES_UNDEAD.isTagged(t.getType())?PotionEffectType.WITHER:PotionEffectType.POISON,100,1);
                }
            }
            case EXECUCAO -> {
                LivingEntity t=aim(p,6).target();
                if(t==null) return false;
                double missing=t.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH).getValue()-t.getHealth();
                w.playSound(at,Sound.ENTITY_PLAYER_ATTACK_CRIT,1.4f,0.6f); w.spawnParticle(Particle.DAMAGE_INDICATOR,t.getLocation().add(0,t.getHeight()/2,0),20,0.4,0.5,0.4,0.1);
                Weapons.hurt(t,14+Math.min(26,missing*0.25),p);
            }
            case CHAMA_ARCANA -> {
                Fireball fire=p.launchProjectile(Fireball.class); fire.setIsIncendiary(false); fire.setYield(0);
                w.playSound(at,Sound.ENTITY_BLAZE_SHOOT,1f,1f);
            }
            case NOVA_GLACIAL -> {
                w.playSound(at,Sound.BLOCK_GLASS_BREAK,1.2f,0.6f); w.spawnParticle(Particle.SNOWFLAKE,at.clone().add(0,1,0),200,3,0.8,3,0.1); ring(at,Particle.SNOWFLAKE,6);
                for(LivingEntity t:near(p,at,6)) { Weapons.hurt(t,8,p); effect(t,PotionEffectType.SLOWNESS,80,3); t.setFreezeTicks(Math.max(t.getFreezeTicks(),200)); }
            }
            case PASSO_ARCANO -> {
                RayTraceResult wall=w.rayTraceBlocks(eye,look,10,FluidCollisionMode.NEVER,true);
                double reach=wall==null?10:wall.getHitPosition().distance(eye.toVector())-0.5;
                for(;reach>1;reach-=0.5) {
                    Location to=at.clone().add(look.clone().multiply(reach));
                    if(fits(to)) { blink(p,to); return true; }
                    // Mirando para o chão, sobe um bloco em vez de desistir.
                    if(fits(to.add(0,1,0))) { blink(p,to); return true; }
                }
                return false;
            }
            case METEORO -> {
                Location target=aim(p,35).end();
                Location rock=target.clone().add(0,18,0);
                w.playSound(target,Sound.ENTITY_WITHER_SHOOT,1.2f,0.5f); ring(target,Particle.FLAME,5);
                plugin.weapons().repeat(25,()->{
                    rock.subtract(0,0.75,0);
                    w.spawnParticle(Particle.LAVA,rock,8,0.5,0.5,0.5,0); w.spawnParticle(Particle.FLAME,rock,40,0.7,0.7,0.7,0.03); w.spawnParticle(Particle.LARGE_SMOKE,rock,12,0.6,0.9,0.6,0.02);
                    if(rock.getY()>target.getY()) return true;
                    w.spawnParticle(Particle.EXPLOSION_EMITTER,target,2); w.playSound(target,Sound.ENTITY_GENERIC_EXPLODE,2f,0.6f);
                    for(LivingEntity t:near(p,target,5.5)) { Weapons.hurt(t,24,p); t.setFireTicks(120); Weapons.push(t,target,0.7,0.6); }
                    return false;
                });
            }
            case PULSO_VITAL -> {
                for(Player ally:group(p,at,8)) if(ally!=p) heal(ally,6);
                heal(p,evolved?12:8); effect(p,PotionEffectType.REGENERATION,120,1);
                w.spawnParticle(Particle.HEART,at.clone().add(0,1.5,0),15,1.5,0.6,1.5,0); w.playSound(at,Sound.BLOCK_BEACON_POWER_SELECT,0.8f,1.5f);
            }
            case LUZ_SAGRADA -> {
                RayTraceResult hit=w.rayTrace(eye,look,20,FluidCollisionMode.NEVER,true,0.5,x->x instanceof LivingEntity t && t!=p && !(t instanceof ArmorStand) && !(t instanceof Player o && o.getGameMode()==GameMode.SPECTATOR));
                if(hit==null || !(hit.getHitEntity() instanceof LivingEntity t)) return false;
                if(!(t instanceof Player) && !canHit(p,t)) return false;
                double length=hit.getHitPosition().distance(eye.toVector());
                for(double dist=1;dist<length;dist+=0.4) w.spawnParticle(Particle.END_ROD,eye.clone().add(look.clone().multiply(dist)),1,0.02,0.02,0.02,0);
                w.playSound(at,Sound.BLOCK_AMETHYST_BLOCK_CHIME,1.4f,1.4f);
                if(t instanceof Player ally) { heal(ally,8); w.spawnParticle(Particle.HEART,ally.getLocation().add(0,2,0),6,0.4,0.3,0.4,0); }
                else Weapons.hurt(t,Tag.ENTITY_TYPES_UNDEAD.isTagged(t.getType())?14:9,p);
            }
            case PURIFICACAO -> {
                w.playSound(at,Sound.ITEM_BOTTLE_FILL_DRAGONBREATH,1f,1.4f); ring(at,Particle.HAPPY_VILLAGER,8);
                for(Player ally:group(p,at,8)) {
                    for(PotionEffect active:ally.getActivePotionEffects()) if(active.getType().getEffectCategory()==PotionEffectType.Category.HARMFUL) ally.removePotionEffect(active.getType());
                    ally.setFireTicks(0); ally.setFreezeTicks(0); heal(ally,4);
                }
            }
            case SANTUARIO -> {
                Location center=at.clone(); w.playSound(at,Sound.BLOCK_BEACON_ACTIVATE,1.2f,1.2f);
                int[] tick={0};
                plugin.weapons().repeat(200,()->{
                    if(!p.isOnline()) return false;
                    if(tick[0]++%20!=0) return true;
                    ring(center,Particle.END_ROD,6); w.spawnParticle(Particle.HAPPY_VILLAGER,center.clone().add(0,0.5,0),40,3,0.3,3,0);
                    for(Player ally:group(p,center,6)) heal(ally,3);
                    for(LivingEntity t:near(p,center,6)) if(Tag.ENTITY_TYPES_UNDEAD.isTagged(t.getType())) Weapons.hurt(t,5,p);
                    return true;
                });
            }
        }
        return true;
    }
}

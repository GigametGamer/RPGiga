package io.github.gigametgamer.rpgiga;

import io.github.gigametgamer.rpgiga.RPGiga.*;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.*;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.*;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Transformation;
import org.joml.Vector3f;
import org.joml.Quaternionf;

import java.util.*;

/** Altar da Evolução: núcleo no centro e cinco oferendas em pedestais a até 5 blocos. */
final class Altar implements Listener {
    static final int RADIUS=5, OFFERINGS=5;
    private static final int LENGTH=150;
    private record Ritual(UUID player,List<ItemDisplay> shown,Set<Block> blocks) {}
    private final RPGiga plugin;
    private final NamespacedKey slotKey;
    private final Map<UUID,Ritual> running=new HashMap<>();

    Altar(RPGiga plugin) { this.plugin=plugin; slotKey=new NamespacedKey(plugin,"altar_slot"); }

    static List<ItemStack> offerings(RPGiga plugin,ClassType type) {
        Content c=plugin.content();
        ItemStack relic=plugin.createRelic(BossType.of(type));
        return switch(type) {
            case MAGO -> List.of(relic,c.create(Content.Item.ESCAMA_DRACONICA),c.create(Content.Item.CRISTAL_MANA),new ItemStack(Material.BLAZE_ROD),c.create(Content.Item.POEIRA_ARCANA));
            case CAVALEIRO -> List.of(relic,c.create(Content.Item.SEIVA_ANCESTRAL),c.create(Content.Item.LINGOTE_ARCANO),new ItemStack(Material.IRON_BLOCK),c.create(Content.Item.PELE_CINZENTA));
            case ASSASSINO -> List.of(relic,c.create(Content.Item.OSSO_AMALDICOADO),c.create(Content.Item.POEIRA_ARCANA),new ItemStack(Material.ENDER_PEARL),new ItemStack(Material.GOLD_BLOCK));
            case BARDO -> List.of(relic,c.create(Content.Item.BRASA_INFERNAL),c.create(Content.Item.CRISTAL_MANA),new ItemStack(Material.GHAST_TEAR),new ItemStack(Material.AMETHYST_SHARD));
            case CURANDEIRO -> List.of(relic,c.create(Content.Item.POEIRA_ARCANA),c.create(Content.Item.LINGOTE_ARCANO),new ItemStack(Material.GOLDEN_APPLE),new ItemStack(Material.GLISTERING_MELON_SLICE));
        };
    }
    static Color color(ClassType type) {
        return Color.fromRGB(switch(type) { case BARDO -> 0xff7ac8; case CAVALEIRO -> 0x9cc4ff; case ASSASSINO -> 0x5ee0a0; case MAGO -> 0xb060ff; case CURANDEIRO -> 0xffd050; });
    }

    // ---- itens apoiados nos blocos

    private static String slot(Block block) { return block.getX()+","+block.getY()+","+block.getZ(); }
    private ItemDisplay shownOn(Block block) {
        for(Entity found:block.getWorld().getNearbyEntities(block.getLocation().add(0.5,1.5,0.5),0.8,1,0.8))
            if(found instanceof ItemDisplay display && slot(block).equals(display.getPersistentDataContainer().get(slotKey,PersistentDataType.STRING))) return display;
        return null;
    }
    private void show(Block block,ItemStack item) {
        block.getWorld().spawn(block.getLocation().add(0.5,1.45,0.5),ItemDisplay.class,display->{
            display.setItemStack(item); display.setBillboard(Display.Billboard.VERTICAL); display.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.GROUND);
            display.setTransformation(new Transformation(new Vector3f(),new Quaternionf(),new Vector3f(1.2f,1.2f,1.2f),new Quaternionf()));
            display.getPersistentDataContainer().set(slotKey,PersistentDataType.STRING,slot(block));
        });
    }
    @EventHandler public void onUse(PlayerInteractEvent e) {
        if(e.getAction()!=Action.RIGHT_CLICK_BLOCK || e.getClickedBlock()==null) return;
        Content.Tile tile=Content.tileOf(e.getClickedBlock());
        if(tile==null || !tile.ritual()) return;
        Player p=e.getPlayer(); Block block=e.getClickedBlock();
        // Agachado com um item na mão ainda dá para construir encostado.
        if(p.isSneaking() && e.getItem()!=null) return;
        e.setCancelled(true);
        if(e.getHand()!=EquipmentSlot.HAND) return;
        if(busy(block)) return;
        ItemDisplay shown=shownOn(block);
        ItemStack held=e.getItem();
        if(shown==null) {
            if(held==null) { plugin.hud().say(p,tile==Content.Tile.PEDESTAL?"§ePedestal vazio: clique com uma oferenda":"§eColoque aqui o Núcleo da Evolução"); return; }
            if(tile==Content.Tile.ALTAR_EVOLUCAO && plugin.content().itemOf(held)!=Content.Item.NUCLEO_EVOLUCAO) { plugin.hud().say(p,"§cNo altar vai o Núcleo da Evolução"); return; }
            if(plugin.isSkillItem(held)) return;
            show(block,held.asOne());
            if(p.getGameMode()!=GameMode.CREATIVE) held.subtract();
            block.getWorld().playSound(block.getLocation(),Sound.BLOCK_AMETHYST_BLOCK_PLACE,1f,1.2f);
            if(tile==Content.Tile.ALTAR_EVOLUCAO) explain(p,block);
            return;
        }
        if(tile==Content.Tile.ALTAR_EVOLUCAO && !p.isSneaking()) { begin(p,block,shown); return; }
        if(held!=null) { plugin.hud().say(p,"§eEsvazie a mão para pegar o item"); return; }
        give(p,shown);
    }
    private void give(Player p,ItemDisplay shown) {
        ItemStack item=shown.getItemStack(); shown.remove();
        for(ItemStack rest:p.getInventory().addItem(item).values()) p.getWorld().dropItemNaturally(p.getLocation(),rest);
        p.playSound(p.getLocation(),Sound.ENTITY_ITEM_PICKUP,0.6f,1f);
    }
    private boolean busy(Block block) { return running.values().stream().anyMatch(ritual->ritual.blocks().contains(block)); }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void onBreak(BlockBreakEvent e) {
        ItemDisplay shown=shownOn(e.getBlock());
        if(shown==null) return;
        e.getBlock().getWorld().dropItemNaturally(e.getBlock().getLocation().add(0.5,0.6,0.5),shown.getItemStack()); shown.remove();
    }
    @EventHandler(ignoreCancelled=true) public void onBreakDuringRitual(BlockBreakEvent e) {
        if(busy(e.getBlock())) e.setCancelled(true);
    }

    // ---- ritual

    private void explain(Player p,Block altar) {
        PlayerData d=plugin.getData(p);
        if(d.type==null || d.evolved) return;
        List<ItemStack> missing=new ArrayList<>(offerings(plugin,d.type)); collect(altar,missing);
        if(missing.isEmpty()) p.sendMessage("§d§lRPGiga §aTudo pronto! Clique no altar com o botão direito para evoluir.");
        else p.sendMessage("§d§lRPGiga §eFalta nos pedestais (até "+RADIUS+" blocos): §f"+String.join("§7, §f",missing.stream().map(plugin::nameOf).toList()));
    }
    /** Tira de missing o que já está nos pedestais e devolve os itens encontrados. */
    private List<ItemDisplay> collect(Block altar,List<ItemStack> missing) {
        List<ItemDisplay> found=new ArrayList<>();
        for(int dx=-RADIUS;dx<=RADIUS;dx++) for(int dz=-RADIUS;dz<=RADIUS;dz++) for(int dy=-2;dy<=2;dy++) {
            if(dx*dx+dz*dz>RADIUS*RADIUS) continue;
            Block block=altar.getRelative(dx,dy,dz);
            if(Content.tileOf(block)!=Content.Tile.PEDESTAL) continue;
            ItemDisplay shown=busy(block)?null:shownOn(block);
            if(shown==null) continue;
            for(Iterator<ItemStack> it=missing.iterator();it.hasNext();) if(plugin.sameItem(it.next(),shown.getItemStack())) { it.remove(); found.add(shown); break; }
        }
        return found;
    }
    private void begin(Player p,Block altar,ItemDisplay core) {
        PlayerData d=plugin.getData(p);
        if(d.type==null) { p.sendMessage("§cEscolha uma classe primeiro: /rpg classe"); return; }
        if(d.evolved) { p.sendMessage("§aSua classe já está evoluída. §7Agache e clique com a mão vazia para pegar o núcleo de volta."); return; }
        if(running.containsKey(p.getUniqueId())) return;
        List<ItemStack> missing=new ArrayList<>(offerings(plugin,d.type));
        List<ItemDisplay> shown=collect(altar,missing);
        if(!missing.isEmpty()) { explain(p,altar); return; }
        shown.addFirst(core);
        // Os itens saem do lugar na animação, então os blocos ficam travados pela posição.
        Set<Block> blocks=new HashSet<>(List.of(altar));
        for(ItemDisplay display:shown) blocks.add(display.getLocation().getBlock().getRelative(0,-1,0));
        // A partir daqui os itens foram consumidos: não persistem se o servidor cair no meio.
        for(ItemDisplay display:shown) { display.setPersistent(false); display.setTeleportDuration(2); display.setBrightness(new Display.Brightness(15,15)); }
        Ritual ritual=new Ritual(p.getUniqueId(),shown,blocks); running.put(p.getUniqueId(),ritual);
        d.evolving=true; plugin.saveNow();
        animate(p,altar.getLocation().add(0.5,1,0.5),ritual,d.type);
    }
    private void animate(Player p,Location center,Ritual ritual,ClassType type) {
        World w=center.getWorld(); Color tint=color(type); var dust=new Particle.DustOptions(tint,1.4f);
        List<double[]> start=ritual.shown().stream().map(s->{ var v=s.getLocation().subtract(center); return new double[]{Math.atan2(v.getZ(),v.getX()),Math.hypot(v.getX(),v.getZ()),v.getY()}; }).toList();
        w.playSound(center,Sound.BLOCK_BEACON_ACTIVATE,1.5f,0.6f);
        p.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS,LENGTH,2,false,false));
        new BukkitRunnable() { int t; @Override public void run() {
            t++; double f=Math.min(1,t/(double)(LENGTH-20)), ease=f*f*(3-2*f);
            // Runas no chão: dois círculos girando e uma estrela de cinco pontas.
            for(int i=0;i<6;i++) {
                double a=t*0.09+i*Math.PI/3, r=RADIUS*Math.min(1,t/30.0);
                w.spawnParticle(Particle.DUST,center.clone().add(Math.cos(a)*r,-0.85,Math.sin(a)*r),1,0,0,0,0,dust);
                w.spawnParticle(Particle.END_ROD,center.clone().add(Math.cos(-a)*r*0.6,-0.85,Math.sin(-a)*r*0.6),1,0,0,0,0);
            }
            if(t>30 && t%2==0) for(int k=0;k<5;k++) {
                double a=k*2*Math.PI/5+t*0.02, b=(k+2)*2*Math.PI/5+t*0.02, s=(t%20)/20.0, r=RADIUS*0.8;
                w.spawnParticle(Particle.DUST,center.clone().add((Math.cos(a)*(1-s)+Math.cos(b)*s)*r,-0.85,(Math.sin(a)*(1-s)+Math.sin(b)*s)*r),2,0,0,0,0,dust);
            }
            // As oferendas sobem, orbitam e se fecham sobre o núcleo.
            for(int i=0;i<ritual.shown().size();i++) {
                ItemDisplay display=ritual.shown().get(i);
                if(!display.isValid()) continue;
                double[] from=start.get(i); double angle=from[0]+ease*Math.PI*7, radius=from[1]*(1-ease), height=from[2]+(3.2-from[2])*Math.min(1,f*1.6);
                Location at=center.clone().add(Math.cos(angle)*radius,height,Math.sin(angle)*radius);
                display.teleport(at);
                if(i>0) w.spawnParticle(Particle.DUST,at,2,0.05,0.05,0.05,0,dust);
                if(i>0 && t%6==0) w.spawnParticle(Particle.ENCHANT,at,4,0.1,0.1,0.1,0.4);
            }
            if(t%15==0) w.playSound(center,Sound.BLOCK_AMETHYST_BLOCK_CHIME,1.6f,(float)(0.6+f*1.2));
            if(t>60 && p.isOnline() && p.getWorld()==w) {
                if(t==61) p.addPotionEffect(new PotionEffect(PotionEffectType.LEVITATION,LENGTH-65,0,false,false));
                double a=t*0.35; for(int k=0;k<2;k++) w.spawnParticle(Particle.DUST,p.getLocation().add(Math.cos(a+k*Math.PI),(t%30)/15.0,Math.sin(a+k*Math.PI)),2,0,0,0,0,dust);
                w.spawnParticle(Particle.DUST,center.clone().add(0,3.2,0).add(p.getLocation().add(0,1,0).subtract(center.clone().add(0,3.2,0)).toVector().multiply((t%10)/10.0)),3,0.03,0.03,0.03,0,dust);
            }
            if(t==LENGTH-20) w.playSound(center,Sound.BLOCK_END_PORTAL_SPAWN,1.2f,1.4f);
            if(t>LENGTH-20) for(int k=0;k<14;k++) w.spawnParticle(Particle.END_ROD,center.clone().add(0,k*0.8,0),1,0.12,0.2,0.12,0.01);
            if(t<LENGTH) return;
            cancel(); w.spawnParticle(Particle.FLASH,center.clone().add(0,3,0),2,0,0,0,0,tint);
            w.spawnParticle(Particle.EXPLOSION_EMITTER,center.clone().add(0,3,0),1); w.spawnParticle(Particle.TOTEM_OF_UNDYING,center.clone().add(0,3,0),200,1.5,1.5,1.5,0.6);
            w.playSound(center,Sound.ENTITY_LIGHTNING_BOLT_THUNDER,1f,1.3f); w.playSound(center,Sound.UI_TOAST_CHALLENGE_COMPLETE,1.4f,1f);
            finish(ritual);
        }}.runTaskTimer(plugin,1L,1L);
    }
    private void finish(Ritual ritual) {
        if(running.remove(ritual.player())==null) return;
        ritual.shown().forEach(Entity::remove);
        Player p=Bukkit.getPlayer(ritual.player());
        if(p==null) return; // saiu no meio: recebe ao entrar de novo (evolving fica salvo)
        p.removePotionEffect(PotionEffectType.LEVITATION); p.addPotionEffect(new PotionEffect(PotionEffectType.SLOW_FALLING,120,0,false,false));
        p.getWorld().spawnParticle(Particle.TOTEM_OF_UNDYING,p.getLocation().add(0,1,0),80,0.5,1,0.5,0.4);
        plugin.completeEvolution(p);
    }
    boolean isEvolving(Player p) { return running.containsKey(p.getUniqueId()); }
    /** Servidor desligando: a evolução já foi paga e fica marcada para a próxima entrada. */
    void stop() { running.values().forEach(ritual->ritual.shown().forEach(Entity::remove)); running.clear(); }
    @EventHandler(ignoreCancelled=true) public void onHurt(EntityDamageEvent e) { if(e.getEntity() instanceof Player p && isEvolving(p) && e.getCause()!=EntityDamageEvent.DamageCause.KILL && e.getCause()!=EntityDamageEvent.DamageCause.VOID) e.setCancelled(true); }
}

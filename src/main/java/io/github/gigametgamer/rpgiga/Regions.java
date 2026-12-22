package io.github.gigametgamer.rpgiga;

import io.github.gigametgamer.rpgiga.RPGiga.BossType;
import org.bukkit.*;
import org.bukkit.block.*;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.generator.structure.Structure;
import org.bukkit.util.BoundingBox;

import java.util.*;

/** Onde cada chefe mora. O ponto é sorteado uma vez por mundo, como a fortaleza do End. */
final class Regions implements Listener {
    static final class Lair {
        String world, place; int x,z; Integer y; boolean defeated;
        Location location() { World w=Bukkit.getWorld(world); return w==null?null:new Location(w,x+0.5,y==null?64:y,z+0.5); }
    }
    private static final int NEAR=104;
    private final RPGiga plugin;
    private final Map<BossType,Lair> lairs=new EnumMap<>(BossType.class);

    Regions(RPGiga plugin) {
        this.plugin=plugin; load();
        Bukkit.getScheduler().runTaskTimer(plugin,this::locateNext,60L,40L);
        Bukkit.getScheduler().runTaskTimer(plugin,this::approach,70L,20L);
    }
    Lair of(BossType type) { return lairs.get(type); }
    static String regionName(BossType type) {
        return switch(type) { case DRAGAO -> "ilha central do End"; case CICLOPE -> "templo da selva"; case PIRATA -> "praia com naufrágio ou tesouro enterrado"; case DEMONIO -> "Nether"; case FEITICEIRO -> "mansão da floresta"; };
    }
    static World.Environment dimension(BossType type) { return type==BossType.DRAGAO?World.Environment.THE_END:type==BossType.DEMONIO?World.Environment.NETHER:World.Environment.NORMAL; }
    int minDistance() { return Math.max(300,plugin.getConfig().getInt("distancia-minima-dos-chefes",300)); }
    /** Ponto de referência do spawn em cada dimensão (o Nether é oito vezes menor). */
    static Location spawnOf(World w) {
        Location main=Bukkit.getWorlds().get(0).getSpawnLocation();
        return w.getEnvironment()==World.Environment.NETHER?new Location(w,main.getX()/8,64,main.getZ()/8):new Location(w,main.getX(),main.getY(),main.getZ());
    }
    static double flat(Location a,double x,double z) { return Math.hypot(a.getX()-x,a.getZ()-z); }

    // ---- arquivo

    private void load() {
        YamlConfiguration file=plugin.readYaml("regioes.yml");
        for(BossType type:BossType.values()) {
            ConfigurationSection s=file.getConfigurationSection(type.id);
            if(s==null) continue;
            Lair lair=new Lair(); lair.world=s.getString("mundo"); lair.place=s.getString("lugar",""); lair.x=s.getInt("x"); lair.z=s.getInt("z");
            if(s.contains("y")) lair.y=s.getInt("y");
            lair.defeated=s.getBoolean("derrotado"); lairs.put(type,lair);
        }
    }
    private void save() {
        YamlConfiguration file=new YamlConfiguration();
        lairs.forEach((type,lair)->{
            file.set(type.id+".mundo",lair.world); file.set(type.id+".lugar",lair.place); file.set(type.id+".x",lair.x); file.set(type.id+".z",lair.z);
            if(lair.y!=null) file.set(type.id+".y",lair.y);
            file.set(type.id+".derrotado",lair.defeated);
        });
        plugin.saveYaml(file,"regioes.yml");
    }
    void defeated(BossType type) { Lair lair=lairs.get(type); if(lair!=null) { lair.defeated=true; save(); } }

    // ---- escolha do lugar

    private void locateNext() {
        for(BossType type:BossType.values()) {
            if(lairs.containsKey(type)) continue;
            World w=Bukkit.getWorlds().stream().filter(x->x.getEnvironment()==dimension(type)).findFirst().orElse(null);
            if(w==null) continue;
            long start=System.nanoTime();
            Lair lair=locate(type,w); lairs.put(type,lair); save();
            plugin.getLogger().info("Regiao de "+type.title+": "+lair.place+" em "+lair.world+" "+lair.x+", "+lair.z+" ("+(System.nanoTime()-start)/1_000_000+" ms).");
            return; // um por vez, para não pesar
        }
    }
    private Lair locate(BossType type,World w) {
        Lair lair=new Lair(); lair.world=w.getName(); lair.place=regionName(type);
        Location spawn=spawnOf(w); Random random=new Random(w.getSeed()^type.ordinal()*7919L);
        // O ponto final pode ficar alguns blocos mais perto que a estrutura.
        double min=minDistance()+(type==BossType.FEITICEIRO?90:40);
        Location found=switch(type) {
            case DRAGAO -> new Location(w,0,64,18);
            case DEMONIO -> { double angle=random.nextDouble()*Math.PI*2, far=min+random.nextInt(120); yield spawn.clone().add(Math.cos(angle)*far,0,Math.sin(angle)*far); }
            case CICLOPE -> nearest(w,spawn,min,50,Structure.JUNGLE_PYRAMID);
            case PIRATA -> nearest(w,spawn,min,30,Structure.SHIPWRECK_BEACHED,Structure.BURIED_TREASURE);
            case FEITICEIRO -> nearest(w,spawn,min,100,Structure.MANSION);
        };
        if(found==null) {
            // Mundo sem a estrutura por perto: usa um ponto fixo, para o chefe nunca ficar de fora.
            double angle=random.nextDouble()*Math.PI*2; found=spawn.clone().add(Math.cos(angle)*(min+300),0,Math.sin(angle)*(min+300)); lair.place="campo aberto";
        }
        lair.x=found.getBlockX(); lair.z=found.getBlockZ(); return lair;
    }
    /** A estrutura mais próxima do spawn que respeite a distância mínima. */
    private static Location nearest(World w,Location spawn,double min,int radius,Structure... kinds) {
        Location best=null;
        for(Structure kind:kinds) {
            List<Location> origins=new ArrayList<>(List.of(spawn));
            for(int i=0;i<8;i++) origins.add(spawn.clone().add(Math.cos(i*Math.PI/4)*(min+500),0,Math.sin(i*Math.PI/4)*(min+500)));
            for(int i=0;i<origins.size();i++) {
                var hit=w.locateNearestStructure(origins.get(i),kind,radius,false);
                if(hit==null) { if(i==0) break; else continue; } // nada nem em volta do spawn
                Location at=hit.getLocation(); double distance=flat(spawn,at.getX(),at.getZ());
                if(distance<min) continue;
                if(best==null || distance<flat(spawn,best.getX(),best.getZ())) best=at;
                if(i==0) break; // a mais próxima de todas já serve
            }
        }
        return best;
    }

    // ---- o chefe aparece dormindo quando alguém chega perto da região

    private void approach() {
        for(var entry:lairs.entrySet()) {
            BossType type=entry.getKey(); Lair lair=entry.getValue();
            World w=Bukkit.getWorld(lair.world);
            if(w==null || lair.defeated || w.getDifficulty()==Difficulty.PEACEFUL || plugin.hasBoss(type)) continue;
            if(w.getPlayers().stream().noneMatch(p->p.getGameMode()!=GameMode.SPECTATOR && flat(p.getLocation(),lair.x,lair.z)<NEAR)) continue;
            if(!loaded(w,lair.x,lair.z,44)) continue;
            Location spot=spot(type,w,lair);
            lair.x=spot.getBlockX(); lair.y=spot.getBlockY(); lair.z=spot.getBlockZ(); save();
            plugin.spawnSleeping(spot,type);
        }
    }
    private static boolean loaded(World w,int x,int z,int r) {
        for(int cx=x-r>>4;cx<=x+r>>4;cx++) for(int cz=z-r>>4;cz<=z+r>>4;cz++) if(!w.isChunkLoaded(cx,cz)) return false;
        return true;
    }
    private Location spot(BossType type,World w,Lair lair) {
        if(lair.y!=null) return lair.location();
        return switch(type) {
            case FEITICEIRO -> { Location inside=insideMansion(w,lair); yield inside!=null?inside:surface(w,lair.x,lair.z,0,40,1,4,true); }
            case DEMONIO -> cavern(w,lair.x,lair.z);
            case CICLOPE -> { BoundingBox box=box(w,lair,Structure.JUNGLE_PYRAMID); int half=box==null?6:(int)Math.max(box.getWidthX(),box.getWidthZ())/2; int cx=box==null?lair.x:(int)box.getCenterX(), cz=box==null?lair.z:(int)box.getCenterZ(); yield surface(w,cx,cz,half+5,half+22,3,5,true); }
            case PIRATA -> surface(w,lair.x,lair.z,3,30,1,4,false);
            case DRAGAO -> surface(w,lair.x,lair.z,0,14,4,7,true);
        };
    }
    private static BoundingBox box(World w,Lair lair,Structure kind) {
        for(int dx=-2;dx<=2;dx++) for(int dz=-2;dz<=2;dz++) for(var found:w.getStructures((lair.x>>4)+dx,(lair.z>>4)+dz,kind)) return found.getBoundingBox();
        return null;
    }
    private static Location insideMansion(World w,Lair lair) {
        BoundingBox box=box(w,lair,Structure.MANSION);
        if(box==null) return null;
        double cx=box.getCenterX(), cz=box.getCenterZ(); Location best=null; double bestScore=Double.MAX_VALUE;
        for(int x=(int)box.getMinX()+2;x<box.getMaxX()-2;x++) for(int z=(int)box.getMinZ()+2;z<box.getMaxZ()-2;z++) {
            if(!w.isChunkLoaded(x>>4,z>>4)) continue;
            double score=Math.hypot(x-cx,z-cz);
            if(score>=bestScore) continue;
            for(int y=(int)box.getMinY();y<=box.getMinY()+10;y++) if(open(w,x,y,z,1,4) && covered(w,x,y,z)) { best=new Location(w,x+0.5,y,z+0.5); bestScore=score; break; }
        }
        return best;
    }
    private static boolean covered(World w,int x,int y,int z) { return w.getHighestBlockYAt(x,z)>y+3; }
    /** Piso firme e espaço livre em volta. */
    private static boolean open(World w,int x,int y,int z,int r,int height) {
        for(int dx=-r;dx<=r;dx++) for(int dz=-r;dz<=r;dz++) {
            Block floor=w.getBlockAt(x+dx,y-1,z+dz);
            if(!floor.getType().isSolid()) return false;
            for(int h=0;h<height;h++) { Block b=w.getBlockAt(x+dx,y+h,z+dz); if(b.isLiquid() || !b.isPassable() && !Tag.WOOL_CARPETS.isTagged(b.getType())) return false; }
        }
        return true;
    }
    /** Trecho mais plano e seco entre os raios; abre uma clareira só em plantas. */
    private static Location surface(World w,int cx,int cz,int from,int to,int r,int height,boolean clear) {
        Block best=null; double bestScore=Double.MAX_VALUE;
        for(int dx=-to;dx<=to;dx+=2) for(int dz=-to;dz<=to;dz+=2) {
            double distance=Math.hypot(dx,dz);
            if(distance<from || distance>to) continue;
            Block floor=WorldGen.ground(w,cx+dx,cz+dz); double score=distance*0.15;
            for(int ex=-r;ex<=r;ex+=Math.max(1,r)) for(int ez=-r;ez<=r;ez+=Math.max(1,r)) {
                Block side=ex==0 && ez==0?floor:WorldGen.ground(w,cx+dx+ex,cz+dz+ez);
                if(side.isLiquid() || !side.getType().isSolid()) score+=40;
                score+=Math.abs(side.getY()-floor.getY())*3;
                if(side.getRelative(0,2,0).getType().isSolid()) score+=2;
            }
            if(score<bestScore) { bestScore=score; best=floor; }
        }
        int x=best.getX(), z=best.getZ(), y=best.getY()+1;
        if(best.isLiquid() || bestScore>=40) platform(w,x,y,z,r+2,height,w.getEnvironment()==World.Environment.THE_END?Material.END_STONE:Material.MOSSY_COBBLESTONE);
        else for(int dx=-r-1;dx<=r+1;dx++) for(int dz=-r-1;dz<=r+1;dz++) for(int h=0;h<height+1;h++) {
            Block b=w.getBlockAt(x+dx,y+h,z+dz);
            if(!b.getType().isAir() && (clear?WorldGen.plant(b.getType()):Tag.LEAVES.isTagged(b.getType()))) b.setType(Material.AIR,false);
            // Degrau do terreno dentro do corpo do chefe.
            else if(b.getType().isSolid() && Math.abs(dx)<=r && Math.abs(dz)<=r && h>0 && natural(b.getType())) b.setType(Material.AIR,false);
        }
        return new Location(w,x+0.5,y,z+0.5);
    }
    private static boolean natural(Material type) { return Set.of(Material.GRASS_BLOCK,Material.DIRT,Material.SAND,Material.STONE,Material.PODZOL,Material.GRAVEL,Material.END_STONE,Material.SANDSTONE).contains(type); }
    private static void platform(World w,int x,int y,int z,int r,int height,Material floor) {
        for(int dx=-r;dx<=r;dx++) for(int dz=-r;dz<=r;dz++) { if(dx*dx+dz*dz>r*r+2) continue; w.getBlockAt(x+dx,y-1,z+dz).setType(floor,false); }
    }
    private static Location cavern(World w,int cx,int cz) {
        for(int ring=0;ring<=40;ring+=2) for(int i=0;i<Math.max(1,ring*2);i++) {
            double a=i*2*Math.PI/Math.max(1,ring*2); int x=cx+(int)Math.round(Math.cos(a)*ring), z=cz+(int)Math.round(Math.sin(a)*ring);
            for(int y=90;y>33;y--) if(w.getBlockAt(x,y,z).getType().isAir() && open(w,x,y,z,2,5)) return new Location(w,x+0.5,y,z+0.5);
        }
        // Só lava e paredes: abre um salão de basalto.
        int y=70; for(int dx=-6;dx<=6;dx++) for(int dz=-6;dz<=6;dz++) for(int h=0;h<8;h++) { Block b=w.getBlockAt(cx+dx,y+h,cz+dz); if(!(b.getState() instanceof Container)) b.setType(Material.AIR,false); }
        platform(w,cx,y,cz,8,6,Material.POLISHED_BASALT);
        return new Location(w,cx+0.5,y,cz+0.5);
    }

    // ---- o Dragão Ancião ocupa o lugar do dragão do fim

    @EventHandler public void onDragon(com.destroystokyo.paper.event.entity.EntityAddToWorldEvent e) {
        if(!(e.getEntity() instanceof EnderDragon dragon) || dragon.getWorld().getEnderDragonBattle()==null) return;
        World w=dragon.getWorld();
        Bukkit.getScheduler().runTask(plugin,()->{
            if(!dragon.isValid()) return;
            dragon.remove(); silence(w);
            Lair lair=lairs.get(BossType.DRAGAO);
            // Ritual dos cristais depois da primeira vitória: chama o Dragão Ancião de volta.
            if(lair!=null && lair.defeated && !plugin.hasBoss(BossType.DRAGAO)) plugin.spawnBoss(lair.location(),BossType.DRAGAO);
        });
    }
    /** Diz ao jogo que o dragão comum não deve voltar nem mostrar a barra dele. */
    private void silence(World w) {
        try {
            Object level=w.getClass().getMethod("getHandle").invoke(w), fight=level.getClass().getMethod("getDragonFight").invoke(level);
            for(String name:List.of("dragonKilled","needsStateScanning")) {
                var field=fight.getClass().getDeclaredField(name); field.setAccessible(true); field.setBoolean(fight,name.equals("dragonKilled"));
            }
            fight.getClass().getMethod("setDirty").invoke(fight);
        } catch(ReflectiveOperationException ex) { plugin.getLogger().warning("Nao foi possivel desligar o dragao comum: "+ex); }
    }
    /** Recompensas do fim: portal de saída, ovo do dragão, passagem para as ilhas e o progresso. */
    void openEnd(World w) {
        var battle=w.getEnderDragonBattle();
        if(battle==null) return;
        silence(w);
        boolean first=!battle.hasBeenPreviouslyKilled();
        // generateEndPortal não abre um portal que já existe fechado; isto é o que o jogo faz quando o dragão morre.
        if(!battle.generateEndPortal(true)) try {
            Object level=w.getClass().getMethod("getHandle").invoke(w), fight=level.getClass().getMethod("getDragonFight").invoke(level);
            fight.getClass().getMethod("spawnExitPortal",boolean.class).invoke(fight,true);
        } catch(ReflectiveOperationException ex) { plugin.getLogger().warning("Nao foi possivel abrir o portal do End: "+ex); }
        Location portal=battle.getEndPortalLocation();
        if(first && portal!=null) w.getHighestBlockAt(portal).getRelative(0,1,0).setType(Material.DRAGON_EGG);
        battle.setPreviouslyKilled(true); battle.spawnNewGateway();
        for(Player p:w.getPlayers()) if(flat(p.getLocation(),0,0)<200) {
            var advancement=Bukkit.getAdvancement(NamespacedKey.minecraft("end/kill_dragon"));
            if(advancement!=null) { var progress=p.getAdvancementProgress(advancement); progress.getRemainingCriteria().forEach(progress::awardCriteria); }
        }
    }
}

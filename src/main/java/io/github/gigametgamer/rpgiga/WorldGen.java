package io.github.gigametgamer.rpgiga;

import org.bukkit.*;
import org.bukkit.block.*;
import org.bukkit.block.data.type.Leaves;
import org.bukkit.event.*;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.noise.SimplexOctaveGenerator;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.*;
import java.util.*;
import java.util.jar.JarFile;

/**
 * Biomas, minérios e cenários do RPGiga. Só mexe em chunks recém-gerados, então nada
 * que os jogadores já exploraram ou construíram é alterado.
 */
final class WorldGen implements Listener {
    enum Zone {
        BOSQUE_ARCANO("Bosque Arcano","Florestas e planícies","Árvores roxas, cristais de mana e Fungos Arcanos. À noite surgem Aprendizes Sombrios.",Material.AMETHYST_CLUSTER),
        TERRAS_CINZAS("Terras Cinzentas","Savanas, desertos e montanhas secas","Chão de cinza vulcânica, árvores queimadas e colunas de basalto. Território dos Lobos das Cinzas.",Material.BASALT),
        COSTA_NAUFRAGOS("Costa dos Naufrágios","Praias e mares","Palmeiras, ossadas e destroços com barris. Marujos Esqueléticos rondam à noite.",Material.BARREL),
        SELVA_ANCESTRAL("Selva Ancestral","Selvas e pântanos","Ruínas cobertas de musgo, vigiadas pelos Guardiões.",Material.MOSS_BLOCK),
        TUNDRA_CRISTAL("Tundra de Cristal","Regiões frias","Espinhos de gelo e mana sob um céu turquesa.",Material.BLUE_ICE),
        ABISMO_MENTAL("Abismo Mental","Nether","Névoa vermelha, espinhos de pedra infernal e muitos Diabretes.",Material.CRYING_OBSIDIAN),
        ILHAS_DRACONICAS("Ilhas Dracônicas","Ilhas externas do End","Ossadas de dragões, blocos de escamas e Dragonetes.",Material.DRAGON_HEAD);
        final String id=name().toLowerCase(Locale.ROOT), title, where, description;
        final Material icon;
        Zone(String title,String where,String description,Material icon) { this.title=title; this.where=where; this.description=description; this.icon=icon; }
    }
    private final RPGiga plugin;
    private final Map<Zone,Biome> biomes=new EnumMap<>(Zone.class);
    private final Map<UUID,SimplexOctaveGenerator> noises=new HashMap<>();

    WorldGen(RPGiga plugin) {
        this.plugin=plugin;
        for(Zone zone:Zone.values()) { Biome found=Registry.BIOME.get(new NamespacedKey("rpgiga",zone.id)); if(found!=null) biomes.put(zone,found); }
        if(biomes.isEmpty()) plugin.getLogger().warning("Biomas novos instalados em world/datapacks/rpgiga: reinicie o servidor uma vez para ativar.");
    }
    int activeBiomes() { return biomes.size(); }

    /** Os biomas são dados do mundo: precisam estar na pasta datapacks antes de o servidor ligar. */
    static void installDatapack(RPGiga plugin,Path jar) {
        try(JarFile zip=new JarFile(jar.toFile())) {
            Path root=Bukkit.getWorldContainer().toPath().resolve(levelName()).resolve("datapacks").resolve("rpgiga");
            for(var entry:Collections.list(zip.entries())) {
                if(entry.isDirectory() || !entry.getName().startsWith("datapack/")) continue;
                Path target=root.resolve(entry.getName().substring("datapack/".length()));
                try(InputStream in=zip.getInputStream(entry)) {
                    byte[] bytes=in.readAllBytes();
                    if(Files.exists(target) && Arrays.equals(Files.readAllBytes(target),bytes)) continue;
                    Files.createDirectories(target.getParent()); Files.write(target,bytes);
                }
            }
        } catch(IOException ex) { plugin.getLogger().warning("Nao foi possivel instalar os biomas: "+ex.getMessage()); }
    }
    private static String levelName() throws IOException {
        Properties config=new Properties();
        try(var in=Files.newBufferedReader(Path.of("server.properties"))) { config.load(in); }
        return config.getProperty("level-name","world");
    }

    // ---- escolha do bioma

    private SimplexOctaveGenerator noise(World w) {
        return noises.computeIfAbsent(w.getUID(),id->{ var made=new SimplexOctaveGenerator(new Random(w.getSeed()^0x5247L),3); made.setScale(1/260.0); return made; });
    }
    private Zone zoneAt(World w,int x,int z,Biome current) {
        String id=current.getKey().getKey();
        double a=noise(w).noise(x,z,0.5,0.5,true), b=noise(w).noise(x+9000,z-9000,0.5,0.5,true);
        return switch(w.getEnvironment()) {
            case NETHER -> a>0.05 && Set.of("nether_wastes","soul_sand_valley","basalt_deltas").contains(id)?Zone.ABISMO_MENTAL:null;
            case THE_END -> a>0 && x*(long)x+z*(long)z>700L*700 && id.startsWith("end_")?Zone.ILHAS_DRACONICAS:null;
            default -> switch(id) {
                case "forest","flower_forest","birch_forest","old_growth_birch_forest","meadow","cherry_grove" -> a>0.12?Zone.BOSQUE_ARCANO:null;
                case "plains","sunflower_plains" -> a>0.25?Zone.BOSQUE_ARCANO:a<-0.35?Zone.TERRAS_CINZAS:null;
                case "savanna","savanna_plateau","desert","badlands","eroded_badlands","wooded_badlands","windswept_savanna","windswept_hills","windswept_gravelly_hills","stony_peaks" -> a<0?Zone.TERRAS_CINZAS:null;
                case "beach","stony_shore","ocean","lukewarm_ocean","warm_ocean","deep_ocean","deep_lukewarm_ocean" -> b>0?Zone.COSTA_NAUFRAGOS:null;
                case "jungle","bamboo_jungle","sparse_jungle","swamp","mangrove_swamp" -> b<0.2?Zone.SELVA_ANCESTRAL:null;
                case "snowy_plains","snowy_taiga","taiga","old_growth_pine_taiga","old_growth_spruce_taiga","grove","snowy_beach","frozen_river" -> a>0?Zone.TUNDRA_CRISTAL:null;
                default -> null;
            };
        };
    }
    @EventHandler public void onChunk(ChunkLoadEvent e) {
        if(!e.isNewChunk()) return;
        World w=e.getWorld(); Chunk chunk=e.getChunk(); int x0=chunk.getX()*16, z0=chunk.getZ()*16;
        Random random=new Random(w.getSeed()^chunk.getX()*341873128712L^chunk.getZ()*132897987541L^77);
        if(w.getEnvironment()==World.Environment.NORMAL) ores(w,x0,z0,random);
        if(biomes.isEmpty() || !plugin.getConfig().getBoolean("biomas-novos",true)) return;
        boolean overworld=w.getEnvironment()==World.Environment.NORMAL;
        int from=overworld?48:w.getMinHeight(), to=overworld?Math.min(w.getMaxHeight(),256):w.getEnvironment()==World.Environment.NETHER?128:w.getMaxHeight();
        Zone[] map=new Zone[16]; Zone main=null;
        for(int i=0;i<16;i++) {
            int x=x0+(i&3)*4+2, z=z0+(i>>2)*4+2;
            Zone zone=map[i]=zoneAt(w,x,z,w.getBiome(x,overworld?w.getHighestBlockYAt(x,z):64,z));
            if(zone==null || !biomes.containsKey(zone)) { map[i]=null; continue; }
            for(int y=from;y<to;y+=4) w.setBiome(x,y,z,biomes.get(zone));
            if(i==5 || main==null) main=zone;
        }
        if(main!=null) { Zone zone=main; Bukkit.getScheduler().runTask(plugin,()->{ if(chunk.isLoaded()) decorate(w,x0,z0,map,zone,random); }); }
    }
    private static void ores(World w,int x0,int z0,Random r) {
        for(int vein=0;vein<4;vein++) {
            int x=x0+2+r.nextInt(12), y=w.getMinHeight()+6+r.nextInt(vein<3?64:110), z=z0+2+r.nextInt(12);
            for(int n=3+r.nextInt(3);n>0;n--) {
                Block block=w.getBlockAt(x,y,z); Material type=block.getType();
                if(type==Material.STONE || type==Material.GRANITE || type==Material.ANDESITE || type==Material.DIORITE) block.setBlockData(Content.dataOf(Content.Tile.MINERIO_MANA),false);
                else if(type==Material.DEEPSLATE || type==Material.TUFF) block.setBlockData(Content.dataOf(Content.Tile.MINERIO_MANA_PROFUNDO),false);
                x=Math.clamp(x+r.nextInt(3)-1,x0,x0+15); y+=r.nextInt(3)-1; z=Math.clamp(z+r.nextInt(3)-1,z0,z0+15);
            }
        }
    }

    // ---- cenário: tudo dentro do próprio chunk

    static boolean plant(Material type) { return Tag.LOGS.isTagged(type) || Tag.LEAVES.isTagged(type) || !type.isSolid() || type==Material.BAMBOO || type==Material.MUSHROOM_STEM || type==Material.BROWN_MUSHROOM_BLOCK || type==Material.RED_MUSHROOM_BLOCK || type==Material.CACTUS || type==Material.COCOA || type==Material.SNOW; }
    /** Bloco do chão, sem contar árvores e plantas. */
    static Block ground(World w,int x,int z) {
        int y=w.getHighestBlockYAt(x,z,HeightMap.MOTION_BLOCKING_NO_LEAVES);
        Block block=w.getBlockAt(x,y,z);
        while(y>w.getMinHeight() && !block.isLiquid() && plant(block.getType())) block=w.getBlockAt(x,--y,z);
        return block;
    }
    private static void put(Block block,Material type) { if(!block.getType().isSolid() || Tag.LEAVES.isTagged(block.getType())) block.setType(type,false); }
    private static void put(Block block,Content.Tile type) { if(!block.getType().isSolid() || Tag.LEAVES.isTagged(block.getType())) block.setBlockData(Content.dataOf(type),false); }
    private static void leaves(Block block,Material type) {
        if(!block.getType().isAir()) return;
        Leaves data=(Leaves)type.createBlockData(); data.setPersistent(true); block.setBlockData(data,false);
    }
    private void decorate(World w,int x0,int z0,Zone[] map,Zone zone,Random r) {
        if(zone==Zone.TERRAS_CINZAS) for(int dx=0;dx<16;dx++) for(int dz=0;dz<16;dz++) if(map[(dz>>2)*4+(dx>>2)]==zone) ash(w,x0+dx,z0+dz,r);
        if(zone==Zone.ABISMO_MENTAL) { nether(w,x0,z0,r); return; }
        for(int tries=zone==Zone.BOSQUE_ARCANO?4:2;tries>0;tries--) scenery(w,x0,z0,map,zone,r);
    }
    private void scenery(World w,int x0,int z0,Zone[] map,Zone zone,Random r) {
        int x=x0+5+r.nextInt(6), z=z0+5+r.nextInt(6);
        if(map[((z-z0)>>2)*4+((x-x0)>>2)]!=zone) return;
        Block floor=ground(w,x,z), up=floor.getRelative(0,1,0);
        if(floor.isLiquid() || !floor.getType().isSolid() || Content.tileOf(floor)!=null && zone!=Zone.TERRAS_CINZAS || up.getType().isSolid()) return;
        double roll=r.nextDouble();
        switch(zone) {
            case BOSQUE_ARCANO -> { if(roll<0.5) tree(up,Material.DARK_OAK_LOG,Material.OAK_LEAVES,7+r.nextInt(4),r); else if(roll<0.58) spikes(w,x,z,r,Content.Tile.BLOCO_MANA,null,Material.AMETHYST_BLOCK); }
            case TERRAS_CINZAS -> { if(roll<0.3) spikes(w,x,z,r,null,Material.BASALT,Material.MAGMA_BLOCK); }
            case TUNDRA_CRISTAL -> { if(roll<0.25) spikes(w,x,z,r,roll<0.08?Content.Tile.BLOCO_MANA:null,Material.PACKED_ICE,Material.BLUE_ICE); }
            case COSTA_NAUFRAGOS -> { if(floor.getY()<w.getSeaLevel()-1) return; if(roll<0.25) palm(up,r); else if(roll<0.32) wreck(up,r); else if(roll<0.4) ribs(up,Material.BONE_BLOCK,2,r); }
            case SELVA_ANCESTRAL -> { if(roll<0.07) ruin(w,x,z,floor.getY(),r); }
            case ILHAS_DRACONICAS -> { if(roll<0.1) { ribs(up,Material.BONE_BLOCK,4,r); put(up,Content.Tile.ESCAMAS_DRACONICAS); } else if(roll<0.2) spikes(w,x,z,r,Content.Tile.ESCAMAS_DRACONICAS,Material.OBSIDIAN,Material.PURPUR_BLOCK); }
            default -> {}
        }
    }
    private static void ash(World w,int x,int z,Random r) {
        for(int y=w.getHighestBlockYAt(x,z);y>w.getSeaLevel()-4;y--) {
            Block block=w.getBlockAt(x,y,z); Material type=block.getType();
            if(Tag.LEAVES.isTagged(type)) block.setType(Material.AIR,false);
            else if(Tag.LOGS.isTagged(type)) block.setType(Material.STRIPPED_DARK_OAK_LOG,false);
            else if(!type.isSolid() && !block.isLiquid()) { if(!type.isAir()) block.setType(Material.AIR,false); }
            else {
                if(Set.of(Material.GRASS_BLOCK,Material.SAND,Material.RED_SAND,Material.COARSE_DIRT,Material.DIRT,Material.GRAVEL,Material.STONE).contains(type)) {
                    double roll=r.nextDouble();
                    if(roll<0.7) block.setBlockData(Content.dataOf(Content.Tile.CINZA_VULCANICA),false); else block.setType(roll<0.85?Material.TUFF:roll<0.99?Material.BASALT:Material.MAGMA_BLOCK,false);
                }
                return;
            }
        }
    }
    private static void tree(Block base,Material log,Material leaf,int height,Random r) {
        for(int y=0;y<height;y++) put(base.getRelative(0,y,0),log);
        for(int dx=-3;dx<=3;dx++) for(int dz=-3;dz<=3;dz++) for(int dy=-2;dy<=3;dy++)
            if(dx*dx+dz*dz+dy*dy*2<=11+r.nextInt(3)) leaves(base.getRelative(dx,height+dy-1,dz),leaf);
        for(int i=0;i<3;i++) { Block lamp=base.getRelative(r.nextInt(5)-2,height-3,r.nextInt(5)-2); if(lamp.getType().isAir() && Tag.LEAVES.isTagged(lamp.getRelative(0,1,0).getType())) lamp.setType(Material.SHROOMLIGHT,false); }
    }
    private static void palm(Block base,Random r) {
        int height=6+r.nextInt(3), lean=r.nextBoolean()?1:-1; Block top=base;
        for(int y=0;y<height;y++) { top=base.getRelative(y>height/2?lean:0,y,0); put(top,Material.JUNGLE_LOG); }
        leaves(top.getRelative(0,1,0),Material.JUNGLE_LEAVES);
        for(int[] d:new int[][]{{1,0},{-1,0},{0,1},{0,-1}}) { for(int i=1;i<=3;i++) leaves(top.getRelative(d[0]*i,i==3?0:1,d[1]*i),Material.JUNGLE_LEAVES); leaves(top.getRelative(d[0]+d[1],0,d[1]-d[0]),Material.JUNGLE_LEAVES); }
    }
    private static void spikes(World w,int x,int z,Random r,Content.Tile tile,Material main,Material accent) {
        for(int i=0;i<4;i++) {
            int sx=x+r.nextInt(5)-2, sz=z+r.nextInt(5)-2, height=(i==0?5:2)+r.nextInt(3); Block floor=ground(w,sx,sz);
            if(floor.isLiquid() || !floor.getType().isSolid()) continue;
            for(int y=0;y<=height;y++) { Block b=floor.getRelative(0,y+1,0); if(y==0 || main==null && y%2==1) put(b,accent); else if(tile!=null && (main==null || y>=height-1)) put(b,tile); else put(b,main==null?accent:main); }
        }
    }
    private static void ribs(Block base,Material bone,int radius,Random r) {
        for(int i=-2;i<=2;i++) {
            put(base.getRelative(0,0,i*2),bone);
            for(int side=-1;side<=1;side+=2) for(int h=0;h<=radius;h++) { if(r.nextInt(7)==0) continue; put(base.getRelative(side*(h==radius?radius-1:radius),h,i*2),bone); }
        }
    }
    private void wreck(Block base,Random r) {
        for(int i=-4;i<=4;i++) for(int side=-2;side<=2;side++) {
            int h=Math.abs(side); if(r.nextInt(5)==0 || Math.abs(i)==4 && h==2) continue;
            put(base.getRelative(side,h==2?1:0,i),Content.Tile.TABUAS_NAUFRAGIO); if(h==2 && r.nextInt(3)==0) put(base.getRelative(side,2,i),Content.Tile.TABUAS_NAUFRAGIO);
        }
        for(int y=1;y<6;y++) put(base.getRelative(0,y,1),Material.STRIPPED_SPRUCE_LOG);
        loot(base.getRelative(0,1,-2),Material.BARREL,r,plugin.content().create(Content.Item.OSSO_AMALDICOADO,1+r.nextInt(2)),new ItemStack(Material.GOLD_NUGGET,3+r.nextInt(9)));
    }
    private void ruin(World w,int x,int z,int y,Random r) {
        for(int dx=-4;dx<=4;dx++) for(int dz=-4;dz<=4;dz++) {
            Block floor=ground(w,x+dx,z+dz); if(floor.isLiquid() || Math.abs(floor.getY()-y)>2) continue;
            boolean edge=Math.abs(dx)==4 || Math.abs(dz)==4, corner=Math.abs(dx)==4 && Math.abs(dz)==4;
            if(r.nextInt(4)!=0) floor.setBlockData(edge?Content.dataOf(Content.Tile.TIJOLOS_ANCESTRAIS):Material.MOSS_BLOCK.createBlockData(),false);
            int height=corner?4+r.nextInt(2):edge?r.nextInt(3):0;
            for(int h=1;h<=height;h++) put(floor.getRelative(0,h,0),Content.Tile.TIJOLOS_ANCESTRAIS);
        }
        loot(ground(w,x,z).getRelative(0,1,0),Material.CHEST,r,plugin.content().create(Content.Item.SEIVA_ANCESTRAL,1+r.nextInt(2)),new ItemStack(Material.EMERALD,1+r.nextInt(3)));
    }
    private void loot(Block at,Material type,Random r,ItemStack... items) {
        if(at.getType().isSolid()) return;
        at.setType(type,false);
        if(!(at.getState() instanceof Container box)) return;
        for(ItemStack item:items) box.getInventory().setItem(r.nextInt(27),item);
        if(r.nextInt(2)==0) box.getInventory().setItem(r.nextInt(27),plugin.content().create(Content.Item.CRISTAL_MANA,1+r.nextInt(4)));
        if(r.nextInt(3)==0) box.getInventory().setItem(r.nextInt(27),plugin.content().create(Content.Item.POCAO_MANA));
    }
    private static void nether(World w,int x0,int z0,Random r) {
        for(int tries=0;tries<3;tries++) {
            int x=x0+3+r.nextInt(10), z=z0+3+r.nextInt(10);
            for(int y=100;y>32;y--) {
                Block floor=w.getBlockAt(x,y,z);
                if(!floor.getType().isSolid() || !floor.getRelative(0,1,0).getType().isAir() || !floor.getRelative(0,6,0).getType().isAir()) continue;
                int height=3+r.nextInt(4);
                for(int h=1;h<=height;h++) put(floor.getRelative(0,h,0),Content.Tile.PEDRA_INFERNAL);
                for(int[] d:new int[][]{{1,0},{-1,0},{0,1},{0,-1}}) for(int h=0;h<=r.nextInt(height);h++) { Block side=floor.getRelative(d[0],h,d[1]); if(h==0 && !side.getType().isSolid()) break; if(h>0) { if(r.nextInt(5)==0) put(side,Material.CRYING_OBSIDIAN); else put(side,Content.Tile.PEDRA_INFERNAL); } }
                y-=12;
            }
        }
    }
}

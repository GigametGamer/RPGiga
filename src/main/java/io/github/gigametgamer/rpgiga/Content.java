package io.github.gigametgamer.rpgiga;

import org.bukkit.*;
import org.bukkit.attribute.*;
import org.bukkit.block.*;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.MultipleFacing;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.player.*;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

/** Itens e blocos próprios do RPGiga, com suas receitas. */
final class Content implements Listener {
    enum Item {
        CRISTAL_MANA("Cristal de Mana","§b",Material.DISC_FRAGMENT_5,"Vem do Minério de Mana. Base de quase tudo."),
        POEIRA_ARCANA("Poeira Arcana","§d",Material.DISC_FRAGMENT_5,"Cai do Fungo Arcano e do Aprendiz Sombrio."),
        LINGOTE_ARCANO("Lingote Arcano","§5",Material.DISC_FRAGMENT_5,"Metal da armadura e do altar."),
        ESCAMA_DRACONICA("Escama Dracônica","§5",Material.DISC_FRAGMENT_5,"Cai do Dragonete e do Dragão Ancião, no End."),
        OSSO_AMALDICOADO("Osso Amaldiçoado","§3",Material.DISC_FRAGMENT_5,"Cai dos Marujos Esqueléticos."),
        BRASA_INFERNAL("Brasa Infernal","§c",Material.DISC_FRAGMENT_5,"Cai dos Diabretes, no Nether."),
        SEIVA_ANCESTRAL("Seiva Ancestral","§a",Material.DISC_FRAGMENT_5,"Cai dos Guardiões de Musgo, na selva."),
        PELE_CINZENTA("Pele Cinzenta","§7",Material.DISC_FRAGMENT_5,"Cai dos Lobos das Cinzas."),
        NUCLEO_EVOLUCAO("Núcleo da Evolução","§6",Material.DISC_FRAGMENT_5,"Vai no centro do Altar da Evolução."),
        POCAO_MANA("Poção de Mana","§9",Material.POTION,"Beba para recuperar 60 de mana."),
        ELIXIR_MANA("Elixir de Mana","§d",Material.POTION,"Beba para encher toda a mana."),
        PERGAMINHO_RETORNO("Pergaminho de Retorno","§e",Material.DISC_FRAGMENT_5,"Botão direito: volta para a sua cama ou para o spawn."),
        ELMO_ARCANO("Elmo Arcano","§d",Material.DIAMOND_HELMET,"+15 de mana máxima."),
        PEITORAL_ARCANO("Peitoral Arcano","§d",Material.DIAMOND_CHESTPLATE,"+15 de mana máxima."),
        CALCAS_ARCANAS("Calças Arcanas","§d",Material.DIAMOND_LEGGINGS,"+15 de mana máxima."),
        BOTAS_ARCANAS("Botas Arcanas","§d",Material.DIAMOND_BOOTS,"+15 de mana máxima.");
        final String id=name().toLowerCase(Locale.ROOT), title, color, description;
        final Material base;
        Item(String title,String color,Material base,String description) { this.title=title; this.color=color; this.base=base; this.description=description; }
        boolean armor() { return base.getMaxDurability()>0; }
    }
    /** A posição na lista define o estado do bloco: não mude a ordem. */
    enum Tile {
        MINERIO_MANA("Minério de Mana","Aparece no subsolo. Quebre com picareta de ferro ou melhor."),
        MINERIO_MANA_PROFUNDO("Minério de Mana Profundo","Mais comum nas camadas de ardósia."),
        BLOCO_MANA("Bloco de Mana","Nove cristais compactados. Brota no Bosque Arcano e na Tundra de Cristal."),
        PEDRA_RUNICA("Pedra Rúnica","Base do altar e dos pedestais."),
        TIJOLOS_RUNICOS("Tijolos Rúnicos","Para construções arcanas."),
        TIJOLOS_ANCESTRAIS("Tijolos Ancestrais","Restos das ruínas da Selva Ancestral."),
        CINZA_VULCANICA("Cinza Vulcânica","Cobre o chão das Terras Cinzentas."),
        PEDRA_INFERNAL("Pedra Infernal","Forma os espinhos do Abismo Mental."),
        ESCAMAS_DRACONICAS("Bloco de Escamas","Aparece nas Ilhas Dracônicas."),
        TABUAS_NAUFRAGIO("Tábuas de Naufrágio","Destroços da Costa dos Naufrágios."),
        ALTAR_EVOLUCAO("Altar da Evolução","Coloque o Núcleo da Evolução em cima."),
        PEDESTAL("Pedestal","Segura uma oferenda, a até 5 blocos do altar.");
        final String id=name().toLowerCase(Locale.ROOT), title, description;
        Tile(String title,String description) { this.title=title; this.description=description; }
        boolean ritual() { return this==ALTAR_EVOLUCAO || this==PEDESTAL; }
        boolean ore() { return this==MINERIO_MANA || this==MINERIO_MANA_PROFUNDO; }
    }
    /** Receita de bancada. O ingrediente é um Material ou um ItemStack do RPGiga. */
    record Recipe(ItemStack result,String[] shape,Map<Character,Object> ingredients) {}

    private static final BlockFace[] SIDES={BlockFace.NORTH,BlockFace.EAST,BlockFace.SOUTH,BlockFace.WEST};
    private final RPGiga plugin;
    private final NamespacedKey itemKey, tileKey, slowKey;
    final Map<String,Recipe> recipes=new LinkedHashMap<>();

    Content(RPGiga plugin) {
        this.plugin=plugin;
        itemKey=new NamespacedKey(plugin,"item_id"); tileKey=new NamespacedKey(plugin,"block_id"); slowKey=new NamespacedKey(plugin,"ore_hardness");
        keepBlockStates();
        registerRecipes();
    }

    /** Os blocos usam estados livres do talo de cogumelo; sem isto o servidor os recalcularia. */
    private void keepBlockStates() {
        try {
            Class<?> type=Class.forName("io.papermc.paper.configuration.GlobalConfiguration");
            Object updates=type.getField("blockUpdates").get(type.getMethod("get").invoke(null));
            updates.getClass().getField("disableMushroomBlockUpdates").setBoolean(updates,true);
        } catch(ReflectiveOperationException ex) {
            plugin.getLogger().warning("Ative block-updates.disable-mushroom-block-updates em config/paper-global.yml para os blocos do RPGiga: "+ex);
        }
    }

    // ---- criação e identificação

    ItemStack create(Item type) {
        ItemStack stack=new ItemStack(type.base); ItemMeta meta=stack.getItemMeta();
        meta.setDisplayName(type.color+type.title); meta.setLore(List.of("§7"+type.description));
        meta.getPersistentDataContainer().set(itemKey,PersistentDataType.STRING,type.id);
        meta.addItemFlags(ItemFlag.HIDE_ADDITIONAL_TOOLTIP);
        if(meta instanceof PotionMeta potion) potion.setColor(Color.fromRGB(0x3a90ff));
        if(type.armor() && plugin.getConfig().getBoolean("modelos-de-itens",true)) {
            var equippable=meta.getEquippable();
            equippable.setSlot(type.base.getEquipmentSlot()); equippable.setModel(new NamespacedKey(plugin,"arcano")); equippable.setEquipSound(Sound.ITEM_ARMOR_EQUIP_DIAMOND);
            meta.setEquippable(equippable);
        }
        if(type==Item.NUCLEO_EVOLUCAO || type==Item.ELIXIR_MANA) meta.setEnchantmentGlintOverride(true);
        plugin.setCustomModel(meta,"misc/"+type.id);
        stack.setItemMeta(meta); return stack;
    }
    ItemStack create(Item type,int amount) { ItemStack stack=create(type); stack.setAmount(amount); return stack; }
    ItemStack create(Tile type) {
        ItemStack stack=new ItemStack(Material.MUSHROOM_STEM); ItemMeta meta=stack.getItemMeta();
        meta.setDisplayName("§f"+type.title); meta.setLore(List.of("§7"+type.description));
        meta.getPersistentDataContainer().set(tileKey,PersistentDataType.STRING,type.id);
        plugin.setCustomModel(meta,"block/"+type.id);
        stack.setItemMeta(meta); return stack;
    }
    ItemStack create(Tile type,int amount) { ItemStack stack=create(type); stack.setAmount(amount); return stack; }
    private static String tag(ItemStack stack,NamespacedKey key) {
        return stack==null || !stack.hasItemMeta()?null:stack.getItemMeta().getPersistentDataContainer().get(key,PersistentDataType.STRING);
    }
    Item itemOf(ItemStack stack) {
        String id=tag(stack,itemKey);
        for(Item type:Item.values()) if(type.id.equals(id)) return type;
        return null;
    }
    Tile tileOf(ItemStack stack) {
        String id=tag(stack,tileKey);
        for(Tile type:Tile.values()) if(type.id.equals(id)) return type;
        return null;
    }
    static BlockData dataOf(Tile type) {
        MultipleFacing data=(MultipleFacing)Material.MUSHROOM_STEM.createBlockData();
        data.setFace(BlockFace.UP,true); data.setFace(BlockFace.DOWN,false);
        for(int i=0;i<4;i++) data.setFace(SIDES[i],(type.ordinal()>>i&1)==1);
        return data;
    }
    static Tile tileOf(Block block) {
        if(block.getType()!=Material.MUSHROOM_STEM) return null;
        MultipleFacing data=(MultipleFacing)block.getBlockData();
        if(!data.hasFace(BlockFace.UP) || data.hasFace(BlockFace.DOWN)) return null;
        int index=0; for(int i=0;i<4;i++) if(data.hasFace(SIDES[i])) index|=1<<i;
        return index<Tile.values().length?Tile.values()[index]:null;
    }
    int manaBonus(Player p) {
        int bonus=0;
        for(ItemStack piece:p.getInventory().getArmorContents()) { Item type=itemOf(piece); if(type!=null && type.armor()) bonus+=15; }
        return bonus;
    }

    // ---- receitas

    void addRecipe(String id,ItemStack result,String[] shape,Map<Character,Object> ingredients) {
        NamespacedKey key=new NamespacedKey(plugin,id);
        Bukkit.removeRecipe(key);
        ShapedRecipe recipe=new ShapedRecipe(key,result); recipe.shape(shape);
        ingredients.forEach((symbol,what)->{
            if(what instanceof Material material) recipe.setIngredient(symbol,material);
            else recipe.setIngredient(symbol,new RecipeChoice.ExactChoice((ItemStack)what));
        });
        Bukkit.addRecipe(recipe);
        recipes.put(id,new Recipe(result,shape,ingredients));
    }
    private void registerRecipes() {
        ItemStack crystal=create(Item.CRISTAL_MANA), dust=create(Item.POEIRA_ARCANA), ingot=create(Item.LINGOTE_ARCANO), rune=create(Tile.PEDRA_RUNICA), mana=create(Tile.BLOCO_MANA);
        String[] ring={"XXX","XCX","XXX"}, square={"XX","XX"};
        addRecipe("poeira_arcana",create(Item.POEIRA_ARCANA,2),new String[]{"C"},Map.of('C',crystal));
        addRecipe("bloco_mana",mana,new String[]{"CCC","CCC","CCC"},Map.of('C',crystal));
        addRecipe("cristal_mana",create(Item.CRISTAL_MANA,9),new String[]{"B"},Map.of('B',mana));
        addRecipe("lingote_arcano",ingot,new String[]{" C ","CGC"," C "},Map.of('C',crystal,'G',Material.GOLD_INGOT));
        addRecipe("pocao_mana",create(Item.POCAO_MANA),new String[]{"C","B"},Map.of('C',crystal,'B',Material.GLASS_BOTTLE));
        addRecipe("elixir_mana",create(Item.ELIXIR_MANA),new String[]{"D","P","L"},Map.of('D',dust,'P',create(Item.POCAO_MANA),'L',ingot));
        addRecipe("pergaminho_retorno",create(Item.PERGAMINHO_RETORNO),new String[]{" D ","PEP"," D "},Map.of('D',dust,'P',Material.PAPER,'E',Material.ENDER_PEARL));
        addRecipe("nucleo_evolucao",create(Item.NUCLEO_EVOLUCAO),new String[]{"DLD","LXL","DLD"},Map.of('D',dust,'L',ingot,'X',Material.DIAMOND));
        addRecipe("elmo_arcano",create(Item.ELMO_ARCANO),new String[]{"LLL","L L"},Map.of('L',ingot));
        addRecipe("peitoral_arcano",create(Item.PEITORAL_ARCANO),new String[]{"L L","LLL","LLL"},Map.of('L',ingot));
        addRecipe("calcas_arcanas",create(Item.CALCAS_ARCANAS),new String[]{"LLL","L L","L L"},Map.of('L',ingot));
        addRecipe("botas_arcanas",create(Item.BOTAS_ARCANAS),new String[]{"L L","L L"},Map.of('L',ingot));
        addRecipe("pedra_runica",create(Tile.PEDRA_RUNICA,8),ring,Map.of('X',Material.STONE,'C',dust));
        addRecipe("tijolos_runicos",create(Tile.TIJOLOS_RUNICOS,4),square,Map.of('X',rune));
        addRecipe("tijolos_ancestrais",create(Tile.TIJOLOS_ANCESTRAIS,8),ring,Map.of('X',Material.MOSSY_COBBLESTONE,'C',create(Item.SEIVA_ANCESTRAL)));
        addRecipe("pedra_infernal",create(Tile.PEDRA_INFERNAL,8),ring,Map.of('X',Material.BLACKSTONE,'C',create(Item.BRASA_INFERNAL)));
        addRecipe("cinza_vulcanica",create(Tile.CINZA_VULCANICA,8),ring,Map.of('X',Material.GRAVEL,'C',create(Item.PELE_CINZENTA)));
        addRecipe("tabuas_naufragio",create(Tile.TABUAS_NAUFRAGIO,8),ring,Map.of('X',Material.DARK_OAK_PLANKS,'C',create(Item.OSSO_AMALDICOADO)));
        addRecipe("escamas_draconicas",create(Tile.ESCAMAS_DRACONICAS,2),square,Map.of('X',create(Item.ESCAMA_DRACONICA)));
        addRecipe("altar_evolucao",create(Tile.ALTAR_EVOLUCAO),new String[]{"LDL","PBP","PPP"},Map.of('L',ingot,'D',Material.DIAMOND,'P',rune,'B',mana));
        addRecipe("pedestal",create(Tile.PEDESTAL,2),new String[]{"PPP"," C ","PPP"},Map.of('P',rune,'C',crystal));
    }
    /** Item do RPGiga em receita comum não vale, e ovo de chefe só para quem já o derrotou. */
    @EventHandler public void onCraft(PrepareItemCraftEvent e) {
        var recipe=e.getRecipe();
        if(recipe==null) return;
        NamespacedKey key=recipe instanceof Keyed keyed?keyed.getKey():null;
        boolean ours=key!=null && key.getNamespace().equals(plugin.getName().toLowerCase(Locale.ROOT));
        if(!ours) {
            for(ItemStack part:e.getInventory().getMatrix()) if(plugin.isOwnItem(part)) { e.getInventory().setResult(null); return; }
        } else if(!(e.getView().getPlayer() instanceof Player p) || !plugin.canCraft(p,key.getKey())) e.getInventory().setResult(null);
    }
    @EventHandler(ignoreCancelled=true) public void onCrafter(CrafterCraftEvent e) {
        NamespacedKey key=e.getRecipe().getKey();
        boolean ours=key.getNamespace().equals(plugin.getName().toLowerCase(Locale.ROOT));
        if(ours) { if(key.getKey().startsWith("ovo_")) e.setCancelled(true); return; }
        if(e.getBlock().getState() instanceof Container box) for(ItemStack part:box.getInventory().getContents()) if(plugin.isOwnItem(part)) { e.setCancelled(true); return; }
    }

    // ---- itens usáveis

    @EventHandler(ignoreCancelled=true) public void onDrink(PlayerItemConsumeEvent e) {
        Item type=itemOf(e.getItem());
        if(type!=Item.POCAO_MANA && type!=Item.ELIXIR_MANA) return;
        Player p=e.getPlayer();
        plugin.addMana(p,type==Item.POCAO_MANA?60:Integer.MAX_VALUE/2);
        p.getWorld().spawnParticle(Particle.ENCHANT,p.getLocation().add(0,1.2,0),50,0.5,0.7,0.5,0.6);
        p.playSound(p.getLocation(),Sound.BLOCK_AMETHYST_BLOCK_CHIME,1.2f,1.3f);
    }
    @EventHandler public void onScroll(PlayerInteractEvent e) {
        if(e.getAction()!=Action.RIGHT_CLICK_AIR && e.getAction()!=Action.RIGHT_CLICK_BLOCK) return;
        if(itemOf(e.getItem())!=Item.PERGAMINHO_RETORNO) return;
        Block clicked=e.getClickedBlock(); Player p=e.getPlayer();
        if(clicked!=null && !p.isSneaking() && (clicked.getType().isInteractable() || tileOf(clicked)!=null && tileOf(clicked).ritual())) return;
        e.setCancelled(true);
        Location home=p.getRespawnLocation(); if(home==null) home=Bukkit.getWorlds().get(0).getSpawnLocation().add(0.5,0,0.5);
        Location from=p.getLocation();
        if(!p.teleport(home)) return;
        from.getWorld().spawnParticle(Particle.REVERSE_PORTAL,from.add(0,1,0),80,0.4,0.8,0.4,0.1);
        p.setFallDistance(0); p.playSound(home,Sound.ENTITY_ENDERMAN_TELEPORT,1f,0.8f);
        if(p.getGameMode()!=GameMode.CREATIVE) e.getItem().subtract();
    }

    // ---- blocos

    @EventHandler(priority=EventPriority.HIGH,ignoreCancelled=true) public void onPlace(BlockPlaceEvent e) {
        Tile type=tileOf(e.getItemInHand());
        if(type!=null) e.getBlockPlaced().setBlockData(dataOf(type),false);
    }
    @EventHandler(priority=EventPriority.HIGH,ignoreCancelled=true) public void onBreak(BlockBreakEvent e) {
        soften(e.getPlayer());
        Tile type=tileOf(e.getBlock());
        if(type==null) return;
        e.setDropItems(false);
        if(e.getPlayer().getGameMode()==GameMode.CREATIVE) return;
        ItemStack tool=e.getPlayer().getInventory().getItemInMainHand(), drop=create(type);
        if(type.ore()) {
            if(!Tag.ITEMS_PICKAXES.isTagged(tool.getType()) || tool.getType()==Material.WOODEN_PICKAXE || tool.getType()==Material.STONE_PICKAXE || tool.getType()==Material.GOLDEN_PICKAXE || tool.getType()==Material.COPPER_PICKAXE) return;
            if(tool.getEnchantmentLevel(Enchantment.SILK_TOUCH)==0) {
                var random=ThreadLocalRandom.current();
                drop=create(Item.CRISTAL_MANA,1+random.nextInt(2)+random.nextInt(1+tool.getEnchantmentLevel(Enchantment.FORTUNE)));
                e.setExpToDrop(2+random.nextInt(4));
            }
        }
        e.getBlock().getWorld().dropItemNaturally(e.getBlock().getLocation().add(0.5,0.5,0.5),drop);
    }
    /** O talo de cogumelo quebra na hora; enquanto o alvo é um bloco nosso, o jogador minera mais devagar. */
    @EventHandler(ignoreCancelled=true) public void onStartBreaking(BlockDamageEvent e) {
        Player p=e.getPlayer(); soften(p);
        Tile type=tileOf(e.getBlock());
        if(type==null || p.getGameMode()==GameMode.CREATIVE) return;
        boolean pickaxe=Tag.ITEMS_PICKAXES.isTagged(e.getItemInHand().getType());
        var speed=p.getAttribute(Attribute.BLOCK_BREAK_SPEED);
        if(speed!=null && type!=Tile.TABUAS_NAUFRAGIO && type!=Tile.CINZA_VULCANICA) speed.addTransientModifier(new AttributeModifier(slowKey,pickaxe?-0.65:-0.9,AttributeModifier.Operation.MULTIPLY_SCALAR_1));
    }
    @EventHandler public void onStopBreaking(BlockDamageAbortEvent e) { soften(e.getPlayer()); }
    private void soften(Player p) { var speed=p.getAttribute(Attribute.BLOCK_BREAK_SPEED); if(speed!=null) speed.removeModifier(slowKey); }

    @EventHandler(ignoreCancelled=true) public void onExplode(EntityExplodeEvent e) { explode(e.blockList()); }
    @EventHandler(ignoreCancelled=true) public void onExplode(BlockExplodeEvent e) { explode(e.blockList()); }
    private void explode(List<Block> blocks) {
        blocks.removeIf(block->{ Tile type=tileOf(block); return type!=null && type.ritual(); });
        for(Block block:blocks) { Tile type=tileOf(block); if(type!=null) block.getWorld().dropItemNaturally(block.getLocation(),create(type)); }
    }
    @EventHandler(ignoreCancelled=true) public void onPush(BlockPistonExtendEvent e) { if(ritual(e.getBlocks())) e.setCancelled(true); }
    @EventHandler(ignoreCancelled=true) public void onPull(BlockPistonRetractEvent e) { if(ritual(e.getBlocks())) e.setCancelled(true); }
    private static boolean ritual(List<Block> blocks) { return blocks.stream().map(Content::tileOf).anyMatch(type->type!=null && type.ritual()); }
}

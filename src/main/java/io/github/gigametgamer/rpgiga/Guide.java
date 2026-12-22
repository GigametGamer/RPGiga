package io.github.gigametgamer.rpgiga;

import io.github.gigametgamer.rpgiga.RPGiga.*;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.inventory.*;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.*;
import java.util.function.Consumer;

/** Menu do /rpg: descrição de tudo o que o mod traz e a página da classe. */
final class Guide implements Listener {
    private static final class Page implements InventoryHolder {
        final Map<Integer,Consumer<Player>> actions=new HashMap<>(); Inventory inv; boolean catalog;
        @Override public Inventory getInventory() { return inv; }
    }
    private final RPGiga plugin;
    Guide(RPGiga plugin) { this.plugin=plugin; }

    private Page page(int size,String title,Material frame) {
        Page page=new Page(); page.inv=Bukkit.createInventory(page,size,title);
        ItemStack pane=RPGiga.item(frame," ",List.of());
        for(int slot=0;slot<size;slot++) if(slot<9 || slot>=size-9 || slot%9==0 || slot%9==8) page.inv.setItem(slot,pane);
        return page;
    }
    private static void put(Page page,int slot,ItemStack icon,Consumer<Player> action) { page.inv.setItem(slot,icon); if(action!=null) page.actions.put(slot,action); }
    private ItemStack icon(String model,Material fallback,String name,List<String> lore) {
        ItemStack stack=RPGiga.item(fallback,name,lore); ItemMeta meta=stack.getItemMeta();
        meta.addItemFlags(ItemFlag.values()); plugin.setCustomModel(meta,model); stack.setItemMeta(meta); return stack;
    }
    /** Cópia só para mostrar: sem as marcas que fazem o item funcionar. */
    private ItemStack show(ItemStack source,List<String> lore) {
        ItemStack stack=source.clone(); ItemMeta meta=stack.getItemMeta(); meta.setLore(lore);
        for(NamespacedKey key:Set.copyOf(meta.getPersistentDataContainer().getKeys())) meta.getPersistentDataContainer().remove(key);
        stack.setItemMeta(meta); return stack;
    }
    private static List<String> wrap(String color,String text) {
        List<String> lines=new ArrayList<>(); StringBuilder line=new StringBuilder();
        for(String word:text.split(" ")) { if(line.length()+word.length()>38) { lines.add(color+line); line.setLength(0); } line.append(line.isEmpty()?"":" ").append(word); }
        lines.add(color+line); return lines;
    }
    private static List<String> lore(Object... parts) {
        List<String> lines=new ArrayList<>();
        for(Object part:parts) if(part instanceof List<?> many) many.forEach(x->lines.add((String)x)); else lines.add((String)part);
        return lines;
    }

    // ---- menu principal

    void openMain(Player p) {
        PlayerData d=plugin.getData(p);
        if(d.type==null) { plugin.openClassMenu(p); return; }
        Page page=page(54,"§8✦ §5GUIA DO RPGIGA §8✦",Material.PURPLE_STAINED_GLASS_PANE);
        String open="§eClique para ver.";
        put(page,4,icon("misc/nucleo_evolucao",Material.NETHER_STAR,"§d§lRPGiga",lore(wrap("§7","Tudo o que o mod acrescenta ao jogo, explicado aqui."))),null);
        put(page,19,icon("egg/dragao",Material.DRAGON_HEAD,"§c§lChefes",lore("§7Onde cada um dorme e o que derruba.",open)),this::openBosses);
        put(page,20,icon("weapon/espada_dragao",Material.IRON_SWORD,"§6§lArmas lendárias",lore("§7As dez armas e a classe de cada uma.",open)),this::openWeapons);
        put(page,21,icon("skill/chama_arcana",Material.BLAZE_POWDER,"§d§lHabilidades",lore("§7As vinte habilidades das cinco classes.",open)),this::openSkills);
        put(page,22,icon("mob/diabrete",Material.HUSK_SPAWN_EGG,"§4§lCriaturas",lore("§7Os novos mobs e o que eles largam.",open)),this::openMobs);
        put(page,23,RPGiga.item(Material.OAK_SAPLING,"§2§lBiomas",lore("§7As novas regiões do mundo.",open)),this::openBiomes);
        put(page,24,icon("block/pedra_runica",Material.AMETHYST_BLOCK,"§b§lBlocos",lore("§7Blocos novos e suas receitas.",open)),q->openTiles(q));
        put(page,25,icon("misc/cristal_mana",Material.DIAMOND,"§9§lItens",lore("§7Materiais, poções, armadura e bússolas.",open)),q->openItems(q));
        put(page,30,icon("block/altar_evolucao",Material.ENCHANTING_TABLE,"§5§lAltar da Evolução",lore("§7Como montar o altar e evoluir.",open)),this::openAltar);
        put(page,32,RPGiga.glowItem(d.type.icon,"§e§lSua classe",lore("§f"+d.type.display+" §7— nível §f"+d.level,open)),this::openClass);
        p.openInventory(page.inv);
    }
    private void back(Page page,Consumer<Player> to) { put(page,page.inv.getSize()-5,RPGiga.item(Material.ARROW,"§fVoltar",List.of()),to); }
    /** Distribui os itens pelas casas de dentro da moldura. */
    private static int[] inside(int size) { return java.util.stream.IntStream.range(9,size-9).filter(s->s%9!=0 && s%9!=8).toArray(); }

    private void openBosses(Player p) {
        Page page=page(27,"§8✦ §4CHEFES §8✦",Material.RED_STAINED_GLASS_PANE); int[] slots={11,12,13,14,15}; int i=0;
        for(BossType b:BossType.values()) {
            boolean beaten=plugin.getData(p).defeated.contains(b.id);
            List<String> lines=lore("§7Região: §f"+Regions.regionName(b),"§7Dorme até você chegar a uns 35 blocos.","§7A 200 blocos ele volta a sentar e","§7recupera a vida bem devagar."," ","§7Relíquia: §d"+b.relicName,"§7Classe ligada: §f"+b.target.display,"§7Armas: §6"+String.join(", ",Arrays.stream(Weapons.Type.values()).filter(t->t.boss.equals(b.id)).map(t->t.title).toList())," ",beaten?"§aReceita do ovo liberada!":"§8Derrote para liberar a receita do ovo.","§eEsquerdo: receita da bússola","§eDireito: receita do ovo");
            put(page,slots[i++],icon("egg/"+b.id,Material.DRAGON_EGG,"§c§l"+b.title,lines),null);
            page.actions.put(slots[i-1],q->openRecipe(q,"bussola_"+b.id,this::openBosses));
        }
        back(page,this::openMain); p.openInventory(page.inv);
    }
    private void openWeapons(Player p) {
        Page page=page(36,"§8✦ §6ARMAS LENDÁRIAS §8✦",Material.ORANGE_STAINED_GLASS_PANE); int i=0;
        for(Weapons.Type t:Weapons.Type.values()) { ItemStack real=plugin.weapons().create(t); put(page,(i<5?11:20)+i++%5,show(real,lore(real.getItemMeta().getLore()," ","§7Cai de: §f"+BossType.parse(t.boss).title)),null); }
        back(page,this::openMain); p.openInventory(page.inv);
    }
    private void openSkills(Player p) {
        Page page=page(54,"§8✦ §dHABILIDADES §8✦",Material.MAGENTA_STAINED_GLASS_PANE); PlayerData d=plugin.getData(p); int col=2;
        for(ClassType type:ClassType.values()) {
            int row=1;
            for(Skills.Skill s:Skills.Skill.of(type)) put(page,row++*9+col,icon("skill/"+s.name().toLowerCase(Locale.ROOT),s.icon,(s.ultimate?"§6§l★ ":"§d§l✦ ")+s.title,lore("§f"+type.display,wrap("§7",s.description),"§8"+s.mana(d)+" de mana • "+s.cooldown(d)+"s",s.ultimate?"§6Só depois de evoluir":"§8Botão direito na barra de itens")),null);
            col++;
        }
        back(page,this::openMain); p.openInventory(page.inv);
    }
    private void openMobs(Player p) {
        Page page=page(27,"§8✦ §4CRIATURAS §8✦",Material.GREEN_STAINED_GLASS_PANE); int slot=10;
        for(Mobs.Kind k:Mobs.Kind.values()) put(page,slot++,icon("mob/"+k.id,Material.HUSK_SPAWN_EGG,"§c"+k.title,lore(wrap("§7",k.description)," ","§7Vida: §f"+(int)k.health+(k.damage>0?" §7• Dano: §f"+(int)k.damage:" §7• §aPacífico"),"§7Larga: "+k.drop.color+k.drop.title)),null);
        back(page,this::openMain); p.openInventory(page.inv);
    }
    private void openBiomes(Player p) {
        Page page=page(27,"§8✦ §2BIOMAS §8✦",Material.LIME_STAINED_GLASS_PANE); int slot=10;
        for(WorldGen.Zone z:WorldGen.Zone.values()) put(page,slot++,RPGiga.item(z.icon,"§a"+z.title,lore("§7Onde: §f"+z.where,wrap("§7",z.description)," ","§8Só em áreas ainda não exploradas")),null);
        back(page,this::openMain); p.openInventory(page.inv);
    }
    private void openTiles(Player p) {
        Page page=page(36,"§8✦ §bBLOCOS §8✦",Material.LIGHT_BLUE_STAINED_GLASS_PANE); int i=0; int[] slots=inside(36);
        for(Content.Tile t:Content.Tile.values()) entry(page,slots[i++],plugin.content().create(t),t.id,t.description,this::openTiles);
        back(page,this::openMain); p.openInventory(page.inv);
    }
    private void openItems(Player p) {
        Page page=page(45,"§8✦ §9ITENS §8✦",Material.BLUE_STAINED_GLASS_PANE); int i=0; int[] slots=inside(45);
        for(Content.Item t:Content.Item.values()) entry(page,slots[i++],plugin.content().create(t),t.id,t.description,this::openItems);
        for(BossType b:BossType.values()) entry(page,slots[i++],plugin.createTracker(b,null),"bussola_"+b.id,"Aponta para a região do chefe: "+Regions.regionName(b)+".",this::openItems);
        back(page,this::openMain); p.openInventory(page.inv);
    }
    private void entry(Page page,int slot,ItemStack real,String recipe,String description,Consumer<Player> from) {
        boolean craftable=plugin.content().recipes.containsKey(recipe);
        put(page,slot,show(real,lore(wrap("§7",description),craftable?"§eClique para ver a receita":"§8Não tem receita")),craftable?q->openRecipe(q,recipe,from):null);
    }
    private void openRecipe(Player p,String id,Consumer<Player> from) {
        Content.Recipe recipe=plugin.content().recipes.get(id);
        if(recipe==null) return;
        if(!plugin.canCraft(p,id)) { p.sendMessage("§cDerrote esse chefe para liberar a receita do ovo."); return; }
        Page page=page(45,"§8✦ §5RECEITA §8✦",Material.GRAY_STAINED_GLASS_PANE);
        for(int row=0;row<recipe.shape().length;row++) for(int col=0;col<recipe.shape()[row].length();col++) {
            Object what=recipe.ingredients().get(recipe.shape()[row].charAt(col));
            if(what!=null) page.inv.setItem((row+1)*9+col+2,what instanceof Material m?new ItemStack(m):show((ItemStack)what,((ItemStack)what).getItemMeta().getLore()));
        }
        page.inv.setItem(23,RPGiga.item(Material.CRAFTING_TABLE,"§7Na bancada",List.of()));
        page.inv.setItem(24,show(recipe.result(),recipe.result().getItemMeta().getLore()));
        back(page,from); p.openInventory(page.inv);
    }
    private void openAltar(Player p) {
        Page page=page(45,"§8✦ §5ALTAR DA EVOLUÇÃO §8✦",Material.PURPLE_STAINED_GLASS_PANE); PlayerData d=plugin.getData(p);
        put(page,11,icon("block/altar_evolucao",Material.ENCHANTING_TABLE,"§d1. Altar",lore("§7Coloque o altar no chão.","§eClique para ver a receita")),q->openRecipe(q,"altar_evolucao",this::openAltar));
        put(page,13,icon("block/pedestal",Material.POLISHED_DEEPSLATE,"§d2. Cinco pedestais",lore("§7Em volta dele, a até 5 blocos.","§eClique para ver a receita")),q->openRecipe(q,"pedestal",this::openAltar));
        put(page,15,icon("misc/nucleo_evolucao",Material.NETHER_STAR,"§d3. Núcleo no centro",lore("§7Botão direito no altar com o núcleo.","§eClique para ver a receita")),q->openRecipe(q,"nucleo_evolucao",this::openAltar));
        put(page,20,RPGiga.item(Material.PAPER,"§d4. Oferendas do "+d.type.display+" →",lore("§7Uma em cada pedestal, em qualquer ordem.","§7Depois clique no altar.")),null);
        int slot=21; for(ItemStack offering:Altar.offerings(plugin,d.type)) { ItemMeta meta=offering.getItemMeta(); put(page,slot++,show(offering,meta.hasLore()?meta.getLore():List.of("§7Item comum do jogo.")),null); }
        back(page,this::openMain); p.openInventory(page.inv);
    }

    // ---- sua classe

    private void openClass(Player p) {
        PlayerData d=plugin.getData(p); Page page=page(36,"§8✦ §eSUA CLASSE §8✦",Material.YELLOW_STAINED_GLASS_PANE);
        put(page,4,RPGiga.glowItem(d.type.icon,"§6§l"+d.type.display,plugin.statusLines(p)),null);
        int slot=10;
        for(Skills.Skill s:Skills.Skill.of(d.type)) put(page,slot++,icon("skill/"+s.name().toLowerCase(Locale.ROOT),s.icon,(s.ultimate?"§6§l★ ":"§d§l✦ ")+s.title,lore(wrap("§7",s.description),"§8"+s.mana(d)+" de mana • "+s.cooldown(d)+"s",s.ultimate && !d.evolved?"§cEvolua no altar para liberar":"§aLiberada")),null);
        slot=15; for(Weapons.Type t:Weapons.Type.values()) if(plugin.weaponClass(t)==d.type) { ItemStack real=plugin.weapons().create(t); put(page,slot++,show(real,lore("§7Você domina esta arma:","§7dano inteiro e habilidade."," ","§7Cai de: §f"+BossType.parse(t.boss).title)),null); }
        put(page,20,RPGiga.item(Material.HOPPER,"§eRepor habilidades",lore("§7Devolve os itens de habilidade à barra.")),q->{ q.closeInventory(); plugin.skills().ensureItems(q); });
        put(page,22,icon("block/altar_evolucao",Material.ENCHANTING_TABLE,d.evolved?"§aClasse evoluída":"§dEvoluir",lore(d.evolved?"§7Você já tem a habilidade suprema.":"§7Veja o que o altar pede.")),d.evolved?null:this::openAltar);
        boolean creative=p.getGameMode()==GameMode.CREATIVE;
        put(page,24,RPGiga.item(creative?Material.COMMAND_BLOCK:Material.BARRIER,creative?"§aTrocar de classe":"§cEscolha permanente",lore(creative?"§7Mantém o nível e a evolução.":"§7Só dá para trocar no modo criativo.")),creative?plugin::openClassMenu:null);
        back(page,this::openMain); p.openInventory(page.inv);
    }

    // ---- catálogo com todos os itens

    void openCatalog(Player p) { openCatalog(p,0); }
    private void openCatalog(Player p,int number) {
        List<ItemStack> all=plugin.catalogItems(); int pages=(all.size()+44)/45;
        Page page=new Page(); page.catalog=true; page.inv=Bukkit.createInventory(page,54,"§8✦ §5CATÁLOGO RPGIGA §8"+(number+1)+"/"+pages);
        for(int i=0;i<45 && number*45+i<all.size();i++) page.inv.setItem(i,all.get(number*45+i));
        if(number>0) put(page,45,RPGiga.item(Material.ARROW,"§fPágina anterior",List.of()),q->openCatalog(q,number-1));
        if(number+1<pages) put(page,53,RPGiga.item(Material.ARROW,"§fPróxima página",List.of()),q->openCatalog(q,number+1));
        p.openInventory(page.inv);
    }

    @EventHandler public void onDrag(InventoryDragEvent e) { if(e.getView().getTopInventory().getHolder(false) instanceof Page) e.setCancelled(true); }
    @EventHandler public void onClick(InventoryClickEvent e) {
        if(!(e.getView().getTopInventory().getHolder(false) instanceof Page page) || !(e.getWhoClicked() instanceof Player p)) return;
        e.setCancelled(true);
        if(e.getClickedInventory()!=page.inv) return;
        String title=e.getView().getTitle();
        if(title.contains("CHEFES") && e.getClick().isRightClick() && e.getSlot()>=11 && e.getSlot()<=15) { openRecipe(p,"ovo_"+BossType.values()[e.getSlot()-11].id,this::openBosses); return; }
        Consumer<Player> action=page.actions.get(e.getSlot());
        if(action!=null) { p.playSound(p.getLocation(),Sound.UI_BUTTON_CLICK,0.4f,1.2f); action.accept(p); return; }
        if(!page.catalog || e.getCurrentItem()==null || e.getCurrentItem().isEmpty()) return;
        if(p.getGameMode()!=GameMode.CREATIVE && !p.hasPermission("rpgiga.admin")) { p.sendMessage("§eO catálogo é só para consulta fora do modo criativo."); return; }
        if(!p.getInventory().addItem(e.getCurrentItem().clone()).isEmpty()) p.sendMessage("§cInventário cheio.");
    }
}

package io.github.gigametgamer.rpgiga;

import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.ShadowColor;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;

import java.util.*;

/** Barra de mana em cima da fome, desenhada com a fonte rpgiga:hud do resource pack. */
final class Hud implements Runnable {
    private static final Key FONT=Key.key("rpgiga","hud");
    private record Message(String text,long until) {}
    private final RPGiga plugin;
    private final Map<UUID,Message> messages=new HashMap<>();
    private final Map<UUID,String> last=new HashMap<>();
    private int runs;

    Hud(RPGiga plugin) { this.plugin=plugin; Bukkit.getScheduler().runTaskTimer(plugin,this,20L,5L); }

    /** Mostra um aviso curto junto da barra, sem que um apague o outro. */
    void say(Player p,String text) { messages.put(p.getUniqueId(),new Message(text,System.currentTimeMillis()+2000)); draw(p,true); }

    @Override public void run() {
        boolean refresh=++runs%4==0; // o jogo apaga a mensagem depois de 3 segundos
        for(Player p:Bukkit.getOnlinePlayers()) draw(p,refresh);
        if(refresh) { messages.keySet().removeIf(id->Bukkit.getPlayer(id)==null); last.keySet().removeIf(id->Bukkit.getPlayer(id)==null); }
    }
    private void draw(Player p,boolean force) {
        Message message=messages.get(p.getUniqueId());
        if(message!=null && message.until()<System.currentTimeMillis()) { messages.remove(p.getUniqueId()); message=null; force=true; }
        String text=message==null?"":message.text();
        boolean bar=plugin.getConfig().getBoolean("barra-de-mana",true) && p.getGameMode()!=GameMode.SPECTATOR && plugin.getData(p).type!=null;
        if(!bar) { if(force && message!=null) p.sendActionBar(Component.text(text)); return; }
        int mana=plugin.getData(p).mana, max=plugin.maxMana(p);
        if(!p.hasResourcePack()) {
            // Sem o pack a fonte viraria quadradinhos: usa texto comum.
            String plain=(text.isEmpty()?"":text+"  §8|  ")+"§9Mana §b"+mana+"§9/"+max;
            if(force || !plain.equals(last.get(p.getUniqueId()))) { last.put(p.getUniqueId(),plain); p.sendActionBar(Component.text(plain)); }
            return;
        }
        String icons=icons(p,mana,max), state=icons+text;
        if(!force && state.equals(last.get(p.getUniqueId()))) return;
        last.put(p.getUniqueId(),state);
        // A barra soma largura zero, então o texto continua centralizado; o deslocamento compensa a metade dele.
        int half=width(text)/2;
        String line=shift(half)+"\uf810"+icons+"\uf811"+shift(-half);
        Component hud=Component.text(line,NamedTextColor.WHITE).font(FONT).shadowColor(ShadowColor.none());
        p.sendActionBar(text.isEmpty()?hud:Component.empty().append(hud).append(LegacyComponentSerializer.legacySection().deserialize(text)));
    }
    /** Dez gotas enchendo da direita para a esquerda, como a fome. Sempre 81 pixels de largura. */
    static String icons(Player p,int mana,int max) {
        int half=mana<=0?0:Math.max(1,Math.min(20,Math.round(mana*20f/max)));
        boolean raised=p.getVehicle() instanceof LivingEntity || p.getRemainingAir()<p.getMaximumAir();
        // Logo acima da fome; sobe uma linha quando há bolhas de ar ou a vida da montaria ali.
        int base=raised?0xe003:0xe000;
        StringBuilder out=new StringBuilder();
        for(int i=9;i>=0;i--) {
            int kind=half>=2*i+2?2:half==2*i+1?1:0;
            // A gota avança 9 pixels; recua 1 para o passo de 8 da barra de fome.
            out.append((char)(base+kind)); if(i>0) out.append("\uf801");
        }
        return out.toString();
    }
    private static String shift(int pixels) { return (pixels<0?"\uf801":"\uf802").repeat(Math.abs(pixels)); }
    /** Largura aproximada na fonte padrão do jogo. */
    static int width(String text) {
        int total=0;
        for(int i=0;i<text.length();i++) {
            char c=text.charAt(i);
            if(c=='§') { i++; continue; }
            total+="i!|.,:;'íì".indexOf(c)>=0?2:c=='l'?3:" It[]\"Í".indexOf(c)>=0?4:"fk()<>{}*".indexOf(c)>=0?5:6;
        }
        return total;
    }
}

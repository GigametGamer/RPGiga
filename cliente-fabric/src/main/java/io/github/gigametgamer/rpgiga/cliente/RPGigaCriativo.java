package io.github.gigametgamer.rpgiga.cliente;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.creativetab.v1.FabricCreativeModeTab;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Mostra numa aba do criativo os itens que o plugin RPGiga envia ao entrar no servidor. */
public final class RPGigaCriativo implements ClientModInitializer {
    private static final Logger LOG = LoggerFactory.getLogger("RPGiga Criativo");

    private record Catalog(byte[] data) implements CustomPacketPayload {
        static final Type<Catalog> TYPE = new Type<>(Identifier.fromNamespaceAndPath("rpgiga", "catalogo"));
        static final StreamCodec<RegistryFriendlyByteBuf, Catalog> CODEC = StreamCodec.of(
                (buf, value) -> buf.writeBytes(value.data),
                buf -> {
                    byte[] data = new byte[buf.readableBytes()];
                    buf.readBytes(data);
                    return new Catalog(data);
                });

        @Override public Type<Catalog> type() { return TYPE; }
    }

    private static List<ItemStack> items = List.of();
    private static CreativeModeTab.ItemDisplayParameters parameters;

    @Override public void onInitializeClient() {
        // Sem itens recebidos a aba fica vazia, e o jogo esconde abas vazias.
        CreativeModeTab tab = FabricCreativeModeTab.builder()
                .title(Component.literal("RPGiga"))
                .icon(() -> {
                    ItemStack icon = new ItemStack(Items.DRAGON_EGG);
                    icon.set(DataComponents.ITEM_MODEL, Identifier.fromNamespaceAndPath("rpgiga", "egg/dragao"));
                    return icon;
                })
                .displayItems((params, output) -> {
                    parameters = params;
                    for (ItemStack item : items) output.accept(item.copy());
                })
                .build();
        Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB, Identifier.fromNamespaceAndPath("rpgiga", "itens"), tab);

        PayloadTypeRegistry.clientboundPlay().register(Catalog.TYPE, Catalog.CODEC);
        ClientPlayNetworking.registerGlobalReceiver(Catalog.TYPE, (payload, context) -> {
            show(tab, read(payload.data, context.player().registryAccess()));
            LOG.info("{} itens do RPGiga recebidos do servidor.", items.size());
        });
        ClientPlayConnectionEvents.DISCONNECT.register((listener, client) -> client.execute(() -> show(tab, List.of())));
    }

    private static void show(CreativeModeTab tab, List<ItemStack> received) {
        items = received;
        // Se o inventário já foi aberto, a aba já foi montada e precisa ser refeita.
        if (parameters != null) tab.buildContents(parameters);
    }

    private static List<ItemStack> read(byte[] data, HolderLookup.Provider registries) {
        List<ItemStack> result = new ArrayList<>();
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(data))) {
            while (in.available() > 0) {
                byte[] item = in.readNBytes(in.readInt());
                var tag = NbtIo.readCompressed(new ByteArrayInputStream(item), NbtAccounter.create(1 << 20));
                ItemStack.CODEC.parse(registries.createSerializationContext(NbtOps.INSTANCE), tag)
                        .resultOrPartial(error -> LOG.warn("Item ignorado: {}", error))
                        .ifPresent(result::add);
            }
        } catch (IOException | RuntimeException ex) {
            LOG.warn("Catálogo inválido recebido do servidor", ex);
        }
        return result;
    }
}

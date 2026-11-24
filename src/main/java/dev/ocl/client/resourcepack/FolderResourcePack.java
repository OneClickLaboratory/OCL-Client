package dev.ocl.client.resourcepack;

import net.minecraft.resource.InputSupplier;
import net.minecraft.resource.ResourcePack;
import net.minecraft.resource.ResourcePackInfo;
import net.minecraft.resource.ResourcePackProfile;
import net.minecraft.resource.ResourceType;
import net.minecraft.resource.metadata.ResourceMetadataSerializer;
import net.minecraft.util.Identifier;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Папка с ресурспаками как один общий пак: ресурсы ищутся во всех паках внутри (поздние по алфавиту сильнее). */
public final class FolderResourcePack implements ResourcePack {
    private final ResourcePackInfo info;
    private final List<ResourcePack> packs = new ArrayList<>();

    private FolderResourcePack(ResourcePackInfo info, List<ResourcePackProfile.PackFactory> factories) {
        this.info = info;
        for (ResourcePackProfile.PackFactory f : factories) {
            try {
                packs.add(f.open(info));
            } catch (Exception e) {
                e.printStackTrace();
            }
        }
    }

    /** Фабрика для ResourcePackProfile. */
    public record Factory(List<ResourcePackProfile.PackFactory> factories) implements ResourcePackProfile.PackFactory {
        @Override
        public ResourcePack open(ResourcePackInfo info) { return new FolderResourcePack(info, factories); }

        @Override
        public ResourcePack openWithOverlays(ResourcePackInfo info, ResourcePackProfile.Metadata metadata) {
            return new FolderResourcePack(info, factories);
        }
    }

    @Override
    public InputSupplier<InputStream> openRoot(String... segments) {
        for (ResourcePack p : packs) {
            InputSupplier<InputStream> s = p.openRoot(segments);
            if (s != null) return s;
        }
        return null;
    }

    @Override
    public InputSupplier<InputStream> open(ResourceType type, Identifier id) {
        for (int i = packs.size() - 1; i >= 0; i--) {
            InputSupplier<InputStream> s = packs.get(i).open(type, id);
            if (s != null) return s;
        }
        return null;
    }

    @Override
    public void findResources(ResourceType type, String namespace, String prefix, ResourcePack.ResultConsumer consumer) {
        for (ResourcePack p : packs) p.findResources(type, namespace, prefix, consumer);
    }

    @Override
    public Set<String> getNamespaces(ResourceType type) {
        Set<String> r = new HashSet<>();
        for (ResourcePack p : packs) r.addAll(p.getNamespaces(type));
        return r;
    }

    @Override
    public <T> T parseMetadata(ResourceMetadataSerializer<T> serializer) throws java.io.IOException {
        for (ResourcePack p : packs) {
            T t = p.parseMetadata(serializer);
            if (t != null) return t;
        }
        return null;
    }

    @Override
    public ResourcePackInfo getInfo() { return info; }

    @Override
    public void close() {
        for (ResourcePack p : packs) p.close();
    }
}

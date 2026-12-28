package com.tcomuse.product;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** AWS 없이 내 컴퓨터에서 해 볼 때 쓰는 폴더. */
class LocalProductImages implements ProductImages {

    private final Path folder;

    LocalProductImages(Path folder) {
        this.folder = folder;
    }

    @Override
    public void save(UUID id, byte[] jpeg) {
        try {
            Files.createDirectories(folder);
            Files.write(folder.resolve(id + ".jpg"), jpeg);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public void delete(List<UUID> ids) {
        ids.forEach(id -> folder.resolve(id + ".jpg").toFile().delete());
    }

    @Override
    public Optional<byte[]> find(UUID id) {
        Path file = folder.resolve(id + ".jpg");
        try {
            return Files.exists(file) ? Optional.of(Files.readAllBytes(file)) : Optional.empty();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}

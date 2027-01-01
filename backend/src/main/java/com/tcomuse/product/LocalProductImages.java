package com.tcomuse.product;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** AWS 없이 내 컴퓨터에서 해 볼 때 쓰는 폴더. */
class LocalProductImages implements ProductImages {

    private static final Logger log = LoggerFactory.getLogger(LocalProductImages.class);
    private final Path folder;

    LocalProductImages(Path folder) {
        this.folder = folder;
    }

    @Override
    public void save(ProductFile id, byte[] bytes) {
        try {
            Files.createDirectories(folder);
            Files.write(folder.resolve(id.filename()), bytes);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public void delete(List<ProductFile> ids) {
        for (ProductFile id : ids) {
            try {
                Files.deleteIfExists(folder.resolve(id.filename()));
            } catch (IOException e) {
                log.warn("쓰지 않는 상품 파일이 남았다: {}", id, e);
            }
        }
    }

    @Override
    public Optional<byte[]> find(ProductFile id) {
        Path file = folder.resolve(id.filename());
        try {
            return Files.exists(file) ? Optional.of(Files.readAllBytes(file)) : Optional.empty();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}

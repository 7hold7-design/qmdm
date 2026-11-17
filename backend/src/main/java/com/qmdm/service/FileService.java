package com.qmdm.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.stream.Stream;

@Service
@Slf4j
public class FileService {

    @Value("${qmdm.files.upload-dir:uploads}")
    private String uploadDir;

    public void deleteFileByUrl(String fileUrl) {
        if (fileUrl == null || fileUrl.isEmpty()) {
            return;
        }
        try {
            String fileName = fileUrl.substring(fileUrl.lastIndexOf('/') + 1);
            Path rootPath = Paths.get(uploadDir);
            if (!Files.exists(rootPath)) {
                log.warn("Upload directory does not exist: {}", rootPath.toAbsolutePath());
                return;
            }

            Path found = null;
            try (Stream<Path> walk = Files.walk(rootPath)) {
                found = walk
                        .filter(Files::isRegularFile)
                        .filter(path -> path.getFileName().toString().equals(fileName))
                        .findFirst()
                        .orElse(null);
            }

            if (found != null) {
                Files.delete(found);
                log.info("File deleted: {}", found.toAbsolutePath());
            } else {
                log.warn("File not found: {}", fileName);
            }
        } catch (IOException e) {
            log.error("Failed to delete file: {}", fileUrl, e);
        }
    }
}

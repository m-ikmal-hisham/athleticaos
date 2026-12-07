package com.athleticaos.backend.config;

import com.athleticaos.backend.services.FileStorageService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.Resource;
import org.springframework.core.io.UrlResource;
import org.springframework.lang.NonNull;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.resource.PathResourceResolver;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Optional;

@Configuration
public class WebMvcConfig implements WebMvcConfigurer {

    private final FileStorageService fileStorageService;

    public WebMvcConfig(
            ObjectProvider<FileStorageService> fileStorageServiceProvider,
            @Value("${app.uploads.dir:uploads}") String uploadsDir) {
        this.fileStorageService = fileStorageServiceProvider.getIfAvailable(() -> new FileStorageService(uploadsDir));
    }

    @Override
    public void addResourceHandlers(@NonNull ResourceHandlerRegistry registry) {
        String uploadsLocation = fileStorageService.getStorageRoot().toUri().toString();
        if (!uploadsLocation.endsWith("/")) {
            uploadsLocation = uploadsLocation + "/";
        }
        registry.addResourceHandler("/uploads/**")
                .addResourceLocations(uploadsLocation)
                .resourceChain(true)
                .addResolver(new ContainedUploadResourceResolver(fileStorageService));
    }

    /**
     * Hardens the legacy {@code /uploads/**} static handler so dotfiles, subdirectories,
     * traversal sequences, non-regular files, and symlinks escaping the uploads root are
     * never served directly.
     */
    static final class ContainedUploadResourceResolver extends PathResourceResolver {

        private final FileStorageService fileStorageService;

        ContainedUploadResourceResolver(FileStorageService fileStorageService) {
            this.fileStorageService = fileStorageService;
        }

        @Override
        protected Resource getResource(@NonNull String resourcePath, @NonNull Resource location) throws IOException {
            String trimmed = resourcePath.startsWith("/") ? resourcePath.substring(1) : resourcePath;
            Optional<Path> resolved = fileStorageService.resolveContainedUploadFile(trimmed);
            if (resolved.isEmpty()) {
                return null;
            }
            Resource resource = new UrlResource(resolved.get().toUri());
            return (resource.exists() && resource.isReadable()) ? resource : null;
        }
    }
}

package com.mahesh.appointments.catalog;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequiredArgsConstructor
public class CategoryController {

    private final CategoryRepository categories;

    record CategoryRequest(
            @NotBlank @Size(max = 100) @Pattern(regexp = ".*[A-Za-z0-9].*") String name,
            UUID parentId,
            boolean requiresVerification) {
    }

    @GetMapping("/v1/public/categories")
    public List<Category> list() {
        return categories.findByActiveTrueOrderByName();
    }

    @PostMapping("/v1/admin/categories")
    @ResponseStatus(HttpStatus.CREATED)
    public Category create(@Valid @RequestBody CategoryRequest request) {
        String slug = request.name().toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("^-|-$", "");

        if (categories.existsBySlug(slug)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Category already exists");
        }
        if (request.parentId() != null) {
            boolean topLevel = categories.findById(request.parentId())
                    .map(parent -> parent.getParentId() == null)
                    .orElse(false);
            if (!topLevel) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid parent category");
            }
        }

        Category category = new Category();
        category.setName(request.name().trim());
        category.setSlug(slug);
        category.setParentId(request.parentId());
        category.setRequiresVerification(request.requiresVerification());
        return categories.save(category);
    }
}
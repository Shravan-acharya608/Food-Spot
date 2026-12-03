package com.foodspot.repository;

import com.foodspot.model.PlatformCategory;
import com.foodspot.model.PlatformSettings;
import org.springframework.stereotype.Repository;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;

@Repository
public class PlatformConfigRepository {

    public static final String SETTINGS = "platformSettings";
    public static final String CATEGORIES = "platformCategories";

    private final FirestoreRepositorySupport support;

    public PlatformConfigRepository(FirestoreRepositorySupport support) {
        this.support = support;
    }

    public Optional<PlatformSettings> getSettings() {
        return support.getById(SETTINGS, "global", PlatformSettings.class);
    }

    public PlatformSettings saveSettings(PlatformSettings settings) {
        settings.setId("global");
        support.setDoc(SETTINGS, "global", settings);
        return settings;
    }

    public List<PlatformCategory> findCategories() {
        List<PlatformCategory> list = support.getAll(CATEGORIES, PlatformCategory.class);
        list.sort(Comparator.comparingInt(PlatformCategory::getDisplayOrder));
        return list;
    }

    public PlatformCategory saveCategory(PlatformCategory category) {
        support.setDoc(CATEGORIES, category.getId(), category);
        return category;
    }

    public void deleteCategory(String id) {
        support.deleteDoc(CATEGORIES, id);
    }
}

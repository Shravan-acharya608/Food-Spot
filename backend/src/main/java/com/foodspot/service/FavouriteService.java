package com.foodspot.service;

import com.foodspot.dto.FavouriteRequest;
import com.foodspot.model.FavouriteItem;
import com.foodspot.model.MenuItem;
import com.foodspot.model.Restaurant;
import com.foodspot.repository.FavouriteRepository;
import com.foodspot.repository.MenuRepository;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class FavouriteService {

    private final FavouriteRepository favouriteRepository;
    private final RestaurantService restaurantService;
    private final MenuRepository menuRepository;

    public FavouriteService(
            FavouriteRepository favouriteRepository,
            RestaurantService restaurantService,
            MenuRepository menuRepository) {
        this.favouriteRepository = favouriteRepository;
        this.restaurantService = restaurantService;
        this.menuRepository = menuRepository;
    }

    public List<FavouriteItem> listFavourites(String uid) {
        return favouriteRepository.findByUid(uid);
    }

    public FavouriteItem addFavourite(String uid, FavouriteRequest req) {
        Restaurant r = restaurantService.getPublicById(req.getRestaurantId());
        String favId = req.getMenuItemId() != null && !req.getMenuItemId().isBlank()
                ? r.getId() + "__" + req.getMenuItemId()
                : r.getId();

        FavouriteItem item = new FavouriteItem();
        item.setId(favId);
        item.setUid(uid);
        item.setRestaurantId(r.getId());
        item.setRestaurantName(r.getName());
        item.setImageUrl(r.getLogoUrl());
        if (req.getMenuItemId() != null && !req.getMenuItemId().isBlank()) {
            MenuItem mi = menuRepository.findItemById(r.getId(), req.getMenuItemId()).orElse(null);
            item.setMenuItemId(req.getMenuItemId());
            if (mi != null) {
                item.setMenuItemName(mi.getName());
                if (mi.getImageUrl() != null && !mi.getImageUrl().isBlank()) {
                    item.setImageUrl(mi.getImageUrl());
                }
            }
        }
        item.setCreatedAt(System.currentTimeMillis());
        return favouriteRepository.save(uid, item);
    }

    public void removeFavourite(String uid, String favId) {
        favouriteRepository.delete(uid, favId);
    }
}

package com.foodspot.repository;

import com.foodspot.model.RestaurantTable;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public class TableRepository {

    public static final String TABLES = "tables";

    private final FirestoreRepositorySupport support;

    public TableRepository(FirestoreRepositorySupport support) {
        this.support = support;
    }

    public List<RestaurantTable> findByRestaurantId(String restaurantId) {
        return support.getSubCollection(RestaurantRepository.COLLECTION, restaurantId, TABLES, RestaurantTable.class);
    }

    public Optional<RestaurantTable> findById(String restaurantId, String tableId) {
        return support.getSubDoc(RestaurantRepository.COLLECTION, restaurantId, TABLES, tableId, RestaurantTable.class);
    }

    public RestaurantTable save(String restaurantId, RestaurantTable table) {
        support.setSubDoc(RestaurantRepository.COLLECTION, restaurantId, TABLES, table.getId(), table);
        return table;
    }

    public void delete(String restaurantId, String tableId) {
        support.deleteSubDoc(RestaurantRepository.COLLECTION, restaurantId, TABLES, tableId);
    }
}

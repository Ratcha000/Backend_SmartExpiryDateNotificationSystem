package com.app.expiry_system.suggestion.repository;

import com.app.expiry_system.suggestion.entity.IngredientPriceMapping;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface IngredientPriceMappingRepository extends JpaRepository<IngredientPriceMapping, String> {

    List<IngredientPriceMapping> findByIngredientNameIn(Collection<String> ingredientNames);

    @Query("select distinct m.productId from IngredientPriceMapping m where m.productId is not null")
    List<String> findMappedProductIds();
}

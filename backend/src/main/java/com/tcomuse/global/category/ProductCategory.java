package com.tcomuse.global.category;

/** 손님에게 보이는 카테고리. 상품 종류의 분야인데, 손님은 옷과 신발을 따로 찾지 않아 셋을 '패션'으로 묶는다. */
public final class ProductCategory {

    /** 종류({@code product_kinds k})의 카테고리를 읽는 SQL. */
    public static final String OF_KIND =
            "CASE WHEN k.domain IN ('의류', '신발', '가방·잡화') THEN '패션' ELSE k.domain END";

    private ProductCategory() {}
}

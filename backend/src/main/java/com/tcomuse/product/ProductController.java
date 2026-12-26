package com.tcomuse.product;

import com.tcomuse.auth.CurrentMember;
import com.tcomuse.global.response.ApiResponse;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/products")
class ProductController {

    private final MyProductQuery myProducts;

    ProductController(MyProductQuery myProducts) {
        this.myProducts = myProducts;
    }

    @GetMapping("/mine")
    ApiResponse<List<MyProductResponse>> mine(CurrentMember me) {
        return ApiResponse.ok(myProducts.findAll(me.id()));
    }
}

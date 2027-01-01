package com.tcomuse.address;

import com.tcomuse.auth.CurrentMember;
import com.tcomuse.global.error.ErrorCode;
import com.tcomuse.global.response.ApiResponse;
import jakarta.validation.Valid;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/addresses")
class AddressController {

    private static final Logger log = LoggerFactory.getLogger(AddressController.class);

    private final AddressService service;

    AddressController(AddressService service) {
        this.service = service;
    }

    @GetMapping
    ApiResponse<List<AddressResponse>> mine(CurrentMember me) {
        return ApiResponse.ok(service.findMine(me.id()));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    ApiResponse<AddressResponse> add(
            @Valid @RequestBody AddressRequest.Add request, CurrentMember me) {
        return ApiResponse.ok(service.add(me.id(), request));
    }

    @PutMapping("/{id}")
    ApiResponse<AddressResponse> change(
            @PathVariable long id,
            @Valid @RequestBody AddressRequest.Change request,
            CurrentMember me) {
        return ApiResponse.ok(service.change(me.id(), id, request));
    }

    @PutMapping("/{id}/default")
    ApiResponse<AddressResponse> useByDefault(@PathVariable long id, CurrentMember me) {
        return ApiResponse.ok(service.useByDefault(me.id(), id));
    }

    @DeleteMapping("/{id}")
    ApiResponse<Void> remove(@PathVariable long id, @RequestParam int version, CurrentMember me) {
        service.remove(me.id(), id, version);
        return ApiResponse.ok();
    }

    // 공통 처리기는 예외 문구를 로그에 적는데, 읽지 못한 JSON의 문구에는 적은 이름이나 주소가 들어간다.
    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<ApiResponse<Void>> unreadable() {
        log.warn("Bad request: 배송지 요청의 본문을 읽지 못했습니다.");
        ErrorCode code = ErrorCode.VALIDATION_ERROR;
        return ResponseEntity.status(code.status())
                .body(ApiResponse.error(code.name(), code.defaultMessage()));
    }
}

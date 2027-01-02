package com.tcomuse.address;

import com.tcomuse.auth.ActiveMembers;
import com.tcomuse.global.error.BusinessException;
import com.tcomuse.global.error.ErrorCode;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 배송지를 저장하고 고치고(R-818), 주문에 받는 곳을 옮겨 적는다.
 *
 * <p>바꾸는 일은 모두 주문과 같은 회원 줄 잠금을 먼저 잡는다. 함께 적는 것을 막지 않는 잠금이면, 탭 두 개가 함께 더할 때 10개를 넘거나 기본이 둘이 된다.
 */
@Service
public class AddressService {

    private static final int MAX_ADDRESSES = 10;

    private final AddressStore store;
    private final ActiveMembers activeMembers;

    AddressService(AddressStore store, ActiveMembers activeMembers) {
        this.store = store;
        this.activeMembers = activeMembers;
    }

    List<AddressResponse> findMine(long memberId) {
        return store.find(memberId);
    }

    /** 똑같은 주소가 있으면 새로 만들지 않는다. 답을 못 받고 다시 보냈거나 두 번 누른 것이다. */
    @Transactional
    AddressResponse add(long memberId, AddressRequest.Add request) {
        activeMembers.lockActive(memberId);
        List<AddressResponse> saved = store.find(memberId);
        Optional<AddressResponse> same =
                saved.stream()
                        .filter(found ->
                                isSame(
                                        found,
                                        request.recipient(),
                                        request.phone(),
                                        request.zonecode(),
                                        request.address(),
                                        request.detail()))
                        .findFirst();
        long id;
        if (same.isPresent()) {
            id = same.get().id();
        } else {
            if (saved.size() >= MAX_ADDRESSES) {
                throw new BusinessException(ErrorCode.ADDRESS_FULL);
            }
            id = store.add(memberId, request, saved.isEmpty(), Instant.now());
        }
        if (request.isDefault()) {
            store.useByDefault(memberId, id);
        }
        return store.find(memberId, id).orElseThrow();
    }

    /** 본 버전이 달라도 저장된 내용이 보낸 것과 같으면 성공이다. 답을 못 받고 다시 보낸 것이다. */
    @Transactional
    AddressResponse change(long memberId, long id, AddressRequest.Change request) {
        activeMembers.lockActive(memberId);
        AddressResponse saved = store.find(memberId, id).orElseThrow(AddressService::missing);
        if (!isSame(
                saved,
                request.recipient(),
                request.phone(),
                request.zonecode(),
                request.address(),
                request.detail())) {
            if (saved.version() != request.version()) {
                throw new BusinessException(ErrorCode.ADDRESS_CHANGED);
            }
            store.change(id, request);
        }
        if (request.isDefault()) {
            store.useByDefault(memberId, id);
        }
        return store.find(memberId, id).orElseThrow();
    }

    @Transactional
    AddressResponse useByDefault(long memberId, long id) {
        activeMembers.lockActive(memberId);
        store.find(memberId, id).orElseThrow(AddressService::missing);
        store.useByDefault(memberId, id);
        return store.find(memberId, id).orElseThrow();
    }

    /** 이미 없으면 성공이다. 남의 것도 없는 것과 똑같이 답한다. */
    @Transactional
    void remove(long memberId, long id, int version) {
        activeMembers.lockActive(memberId);
        Optional<AddressResponse> found = store.find(memberId, id);
        if (found.isEmpty()) {
            return;
        }
        if (found.get().version() != version) {
            throw new BusinessException(ErrorCode.ADDRESS_CHANGED);
        }
        store.remove(id);
        if (found.get().isDefault()) {
            store.newest(memberId).ifPresent(next -> store.useByDefault(memberId, next));
        }
    }

    /**
     * 화면에서 본 배송지를 이 주문의 받는 곳으로 옮겨 적는다. 없거나, 남의 것이거나, 그사이 고쳤으면 거절하며 셋을 구별해 알리지 않는다. 회원 줄을 잠근 주문의
     * 트랜잭션에서 부른다.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public AddressResponse requireSeen(long memberId, long addressId, int version) {
        return store.find(memberId, addressId)
                .filter(found -> found.version() == version)
                .orElseThrow(() -> new BusinessException(ErrorCode.ADDRESS_CHANGED));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void copyToOrder(long orderId, AddressResponse seen) {
        store.copyToOrder(orderId, seen);
    }

    /** 이 주문이 본 배송지와 버전. 받는 곳이 없는 주문(전에 산 것, 결제하지 않고 끝난 것)이면 비어 있다. */
    public Optional<Seen> seenBy(long orderId) {
        return store.seenBy(orderId);
    }

    /** 결제하지 않고 끝난 주문은 보낼 일이 없어 받는 곳을 지운다. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void dropFromOrder(long orderId) {
        store.dropFromOrder(orderId);
    }

    public record Seen(long addressId, int version) {}

    private static boolean isSame(
            AddressResponse saved,
            String recipient,
            String phone,
            String zonecode,
            String address,
            String detail) {
        return saved.recipient().equals(recipient)
                && saved.phone().equals(phone)
                && saved.zonecode().equals(zonecode)
                && saved.address().equals(address)
                && saved.detail().equals(detail);
    }

    private static BusinessException missing() {
        return new BusinessException(ErrorCode.NOT_FOUND, "없는 배송지입니다.");
    }
}

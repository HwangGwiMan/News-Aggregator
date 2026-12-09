package io.github.hwanggwiman.newsaggregator.service;

import io.github.hwanggwiman.newsaggregator.repository.ItemBookmarkRepository;
import io.github.hwanggwiman.newsaggregator.repository.ItemRepository;
import java.time.Clock;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 기사 즐겨찾기 추가·해제. 둘 다 멱등이다: 같은 요청을 여러 번 보내도 결과가 같다
 * (화면에서 버튼을 빠르게 두 번 눌러도, 네트워크 오류 뒤 다시 보내도 안전하다).
 *
 * <p>바뀐 행이 0개일 때만 기사가 있는지 따로 확인한다. 흔한 경우(처음 추가, 즐겨찾기 해제)는 쿼리 한 번이다.
 */
@Service
public class ItemBookmarkService {

    private final ItemBookmarkRepository bookmarkRepository;
    private final ItemRepository itemRepository;
    private final Clock clock;

    public ItemBookmarkService(ItemBookmarkRepository bookmarkRepository, ItemRepository itemRepository, Clock clock) {
        this.bookmarkRepository = bookmarkRepository;
        this.itemRepository = itemRepository;
        this.clock = clock;
    }

    /** @throws ItemNotFoundException 없는 기사 */
    @Transactional
    public void bookmark(Long itemId) {
        // 0이면 "이미 즐겨찾기"이거나 "없는 기사". 앞은 그대로 성공이다
        if (bookmarkRepository.insertIfAbsent(itemId, clock.instant()) == 0) {
            requireItem(itemId);
        }
    }

    /** @throws ItemNotFoundException 없는 기사. 즐겨찾기가 아닌 기사는 그대로 성공이다 */
    @Transactional
    public void unbookmark(Long itemId) {
        if (bookmarkRepository.deleteByItemId(itemId) == 0) {
            requireItem(itemId);
        }
    }

    private void requireItem(Long itemId) {
        if (!itemRepository.existsById(itemId)) {
            throw new ItemNotFoundException(itemId);
        }
    }
}

import { onScopeDispose, reactive } from 'vue'
import { describeError, isAbortError } from '@/api/client'
import { bookmarkItem, unbookmarkItem } from '@/api/items'
import type { ItemResponse } from '@/api/types'

interface Sync {
  /** 사용자가 마지막으로 누른 결과 (화면에 보이는 값) */
  desired: boolean
  /** 서버가 받아들인 것으로 아는 값. 실패하면 이 값으로 되돌린다 */
  confirmed: boolean
}

/**
 * 기사 즐겨찾기 버튼(별)의 상태와 요청 (#94).
 *
 * - **누르면 바로 바꾼다**(낙관적 갱신): 읽으면서 여러 기사에 연달아 누르는 버튼이라 응답을 기다리며 막히면 불편하다.
 *   API가 멱등(PUT/DELETE, 이미 그 상태여도 204)이고 실패할 일이 드물다. 소스 행 버튼이 "서버 응답으로만" 바꾸는 것과 다른 이유
 * - **기사마다 요청은 하나씩**: 응답을 기다리는 동안 또 누르면 원하는 값만 바꿔 두고, 응답이 오면 원하는 값이
 *   서버 값과 다를 때만 한 번 더 보낸다. 켜고 끄고 켜도 요청은 많아야 둘이고 마지막에 누른 값으로 끝난다.
 *   PUT과 DELETE를 한꺼번에 보내면 서로 다른 연결로 나가 서버에 닿는 순서가 바뀔 수 있다
 * - 실패하면 서버가 받아들인 값으로 되돌리고 그 기사에 이유를 남긴다. 다시 누르면 지운다
 * - 서버가 받아들이면 `onConfirmed`로 목록의 기사 값도 고친다(`useItems.setBookmarked`). 원하는 값이 없어도 맞게 보이도록
 */
export function useBookmarks(onConfirmed: (id: number, bookmarked: boolean) => void) {
  /** 요청이 끝나지 않은 기사 (id → 원하는 값·서버 값). 여기 없으면 기사의 값 그대로 */
  const syncing = reactive(new Map<number, Sync>())
  /** 바꾸지 못한 기사 (id → 안내 문구) */
  const errors = reactive(new Map<number, string>())
  // 화면을 떠나면 기다리던 요청을 버린다. 서버에는 이미 갔을 수 있지만 다시 들어오면 목록이 서버 값으로 보여 준다
  const controller = new AbortController()

  /** 화면에 보일 값: 요청 중이면 마지막에 누른 값, 아니면 서버가 준 값 */
  function isBookmarked(item: ItemResponse): boolean {
    return syncing.get(item.id)?.desired ?? item.bookmarked
  }

  function toggle(item: ItemResponse): void {
    errors.delete(item.id)
    const current = syncing.get(item.id)
    if (current) {
      // 요청 중: 원하는 값만 바꾼다. 진행 중인 요청이 끝나면 sync가 이어서 맞춘다
      current.desired = !current.desired
      return
    }
    syncing.set(item.id, { desired: !item.bookmarked, confirmed: item.bookmarked })
    void sync(item.id)
  }

  async function sync(id: number): Promise<void> {
    const state = syncing.get(id)!
    while (state.desired !== state.confirmed) {
      const target = state.desired
      try {
        await (target ? bookmarkItem : unbookmarkItem)(id, controller.signal)
      } catch (e) {
        if (controller.signal.aborted || isAbortError(e)) return
        syncing.delete(id)
        errors.set(id, `즐겨찾기를 바꾸지 못했습니다. ${describeError(e)}`)
        return
      }
      state.confirmed = target
      onConfirmed(id, target)
    }
    syncing.delete(id)
  }

  onScopeDispose(() => controller.abort())

  return { isBookmarked, toggle, errors }
}

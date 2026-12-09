import { defaultKind, kinds } from './mock-data.js'

const browse = { id: 'browse', label: '浏览', icon: 'browse' }
const history = { id: 'history', label: '历史', icon: 'history' }
const updates = { id: 'updates', label: '作品更新', icon: 'refresh' }
const favorites = { id: 'favorites', label: '收藏', icon: 'bookmark' }
const rootItems = [browse, history, updates, favorites]
const readingFavoriteViews = [
  { id: 'favorites', label: '书架', icon: 'shelf' },
  { id: 'chapters', label: '章节', icon: 'list' },
]

const navigationByKind = new Map(kinds.map((kind) => [kind.id, {
  kind,
  items: rootItems,
  defaultId: browse.id,
  historyLabel: kind.units ? '阅读历史' : '观看历史',
  favoriteViews: kind.onShelf ? readingFavoriteViews : [],
}]))

export const navigationForKind = (kind) => navigationByKind.get(kind) ?? navigationByKind.get(defaultKind)

export function destinationLocation(id, kindId, favoriteView) {
  const { kind, items, defaultId, favoriteViews } = navigationForKind(kindId)
  const destination = items.some((item) => item.id === id) ? id : defaultId
  const view = destination === 'favorites' ? favoriteViews.find(({ id }) => id === favoriteView) : null
  return { name: view?.id ?? destination, params: { kind: kind.id } }
}

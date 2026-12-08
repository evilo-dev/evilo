export const kinds = [
  { id: 'manga', label: '漫画', icon: 'book', units: 6, unit: '页', onShelf: true },
  { id: 'novel', label: '小说', icon: 'novel', units: 4, unit: '节', onShelf: true },
  { id: 'anime', label: '番剧', icon: 'anime' },
  { id: 'film', label: '影视剧', icon: 'film' },
]

export const defaultKind = kinds[0].id

export const initialSources = [
  { id: 'reading', name: '阅读示例源', url: 'https://reading.example/plugins.json', enabled: true, allowHttp: false },
  { id: 'video', name: '视频示例源', url: 'https://video.example/plugins.json', enabled: true, allowHttp: false },
]

export const plugins = [
  {
    id: 'paper-moon', name: '纸月漫画', source: 'reading', kinds: ['manga'], mark: '月', tone: 'indigo',
    publisher: '纸月工作室', description: '连载漫画与独立短篇。', releases: ['1.3.0', '1.2.0'],
    catalogTags: ['剧情', '日常', '悬疑'], catalogAction: '作品排序',
  },
  { id: 'parallel', name: '平行书库', source: 'reading', kinds: ['manga', 'novel'], mark: '平', tone: 'sand', publisher: '平行编辑部', description: '漫画与故事的合集。', releases: ['1.1.0'] },
  { id: 'lantern', name: '提灯文库', source: 'reading', kinds: ['novel'], mark: '灯', tone: 'green', publisher: '提灯文库', description: '原创小说与旅行札记。', releases: ['1.0.0'] },
  { id: 'lightframe', name: '光帧片库', source: 'video', kinds: ['anime', 'film'], mark: '光', tone: 'blue', publisher: '光帧放映社', description: '动画剧集与独立电影。', releases: ['1.2.0'] },
  { id: 'sunday', name: '周日放映室', source: 'video', kinds: ['film'], mark: '映', tone: 'rose', publisher: '周日影像', description: '剧情短片与纪录片。', releases: ['1.1.0', '1.0.0'], thirdParty: true },
]

export const initialInstallations = { 'paper-moon': '1.2.0', parallel: '1.1.0', lantern: '1.0.0', lightframe: '1.2.0' }

// Chapter IDs belong to a work and are independent of its titles and display order.
const chapterEntries = (...entries) => entries.map(([id, title, group]) => ({ id, title, group }))

export const works = [
  {
    id: 'moon-platform', plugin: 'paper-moon', kind: 'manga', title: '月台以外', author: '陆未',
    art: 'moon', colors: ['#202944', '#F4CA8F', '#90B4C1'],
    description: '末班列车停在了线路图上没有的一站。值夜的实习站务员决定跟着一张手写车票，找出消失的那条支线。',
    tags: ['剧情', '悬疑'],
    chapters: chapterEntries(['last-train', '末班车', '正篇'], ['missing-station', '消失的站名', '正篇'],
      ['seventh-station', '第七站', '正篇'], ['return-ticket', '返程车票', '番外']),
  },
  {
    id: 'summer-circuit', plugin: 'paper-moon', kind: 'manga', title: '夏日回路', author: '听潮',
    art: 'canal', colors: ['#214940', '#E6D390', '#91BFA3'],
    description: '两个朋友沿河骑行，试着用一台只能录十秒的旧录音机收集整个夏天。',
    tags: ['日常'],
    chapters: chapterEntries(['along-river', '沿河而行'], ['ten-seconds', '十秒钟'], ['orange-soda', '橘子汽水']),
  },
  {
    id: 'lost-letter', plugin: 'paper-moon', kind: 'manga', title: '失物招领处的信，请在这场雪结束前寄出', author: '白砂',
    art: null,
    description: '失物招领处留着一封没有地址的信，柜台新来的管理员只有下雪的这几天可以找到收件人。',
    tags: ['剧情'],
    chapters: chapterEntries(['third-drawer', '第三个抽屉'], ['before-snow', '雪落之前'], ['recipient', '收件人']),
    chapterCheckError: '示例检查未取得完整章节列表',
  },
  {
    id: 'map-room', plugin: 'parallel', kind: 'manga', title: '地图室来信', author: '方尺',
    art: 'tower', colors: ['#453148', '#F0BEAD', '#A58FC2'],
    description: '一张每到午夜才出现的地图，画出了城里从来没人走过的路。',
    chapters: chapterEntries(['small-window', '一扇小窗'], ['blank-block', '空白的街区'], ['redraw', '重画']),
    chapterCheckError: '此示例章节列表需要授权，原型不请求授权',
  },
  {
    id: 'sea-files', plugin: 'parallel', kind: 'novel', title: '海风档案', author: '林见海',
    art: 'sea', colors: ['#225168', '#EEDCB1', '#82C0BC'],
    description: '在即将撤站的海岸气象站，值班员开始整理三十年来从未寄出的观测札记。',
    chapters: chapterEntries(['no-rain', '今晚没有雨'], ['tide-station', '潮汐观测站'], ['coastal-letter', '沿岸来信'], ['last-reading', '最后一次读数']),
  },
  {
    id: 'north-lantern', plugin: 'lantern', kind: 'novel', title: '纸灯往北', author: '纪野',
    art: 'tower', colors: ['#472E31', '#FFC98C', '#E38969'],
    description: '一间只在冬天开门的修灯铺，向每位客人索取一个关于远方的故事。',
    chapters: chapterEntries(['lamp-at-door', '门口的灯'], ['north-wind', '第一阵北风'], ['distant-name', '远方的名字']),
  },
  {
    id: 'river-notes', plugin: 'lantern', kind: 'novel', title: '沿河的笔记', author: '',
    art: 'canal', colors: ['#352E26', '#F2C78F', '#AF9D79'],
    description: '一册从渡口捡来的手记，记录了沿河十二座小镇的早晨。',
    chapters: chapterEntries(['ferry', '渡口'], ['first-morning', '第一个早晨'], ['south-bank', '河流的南岸']),
  },
  {
    id: 'after-orbit', plugin: 'lightframe', kind: 'anime', title: '轨道之后', author: '光帧制片组',
    art: 'orbit', colors: ['#262B4A', '#F9D0A9', '#AFB8EA'],
    description: '空间站换班的最后一周，一组见习工程师接收到一条没有发送地址的调度指令。',
    chapters: chapterEntries(['handover', '换班'], ['signal', '讯号'], ['after-orbit', '轨道之后']),
  },
  {
    id: 'late-rain', plugin: 'lightframe', kind: 'film', title: '十一点的雨', author: '陈霁',
    art: 'rain', colors: ['#1D3437', '#FFC629', '#6C9D98'],
    description: '深夜的候车亭，两个人因一场没有预报的雨走错了回家的路。',
    chapters: chapterEntries(['feature', '正片']),
  },
  {
    id: 'sunday-screen', plugin: 'sunday', kind: 'film', title: '周日放映厅', author: '周日影像',
    art: 'rain', colors: ['#392736', '#FAAB85', '#B97897'],
    description: '老电影院歇业前的最后一场，一个社区用各自拍的短片代替了原定的电影。',
    chapters: chapterEntries(['feature', '正片']),
    chapterCheckVersion: '1.1.0',
  },
]

export const demoChapters = {
  'moon-platform': { id: 'platform-dawn', title: '清晨的月台', group: '正篇' },
  'sea-files': { id: 'morning-tide', title: '清晨的潮汐' },
  'after-orbit': { id: 'return-signal', title: '返航讯号' },
}

export const initialFavorites = ['moon-platform', 'sea-files', 'north-lantern', 'after-orbit', 'late-rain']

export const initialProgress = {
  'river-notes': { chapterId: 'first-morning', unit: 2, updatedAt: Date.parse('2025-05-18T15:20:00Z') },
  'moon-platform': { chapterId: 'seventh-station', unit: 2, updatedAt: Date.parse('2025-05-18T13:36:00Z') },
  'sea-files': { chapterId: 'tide-station', unit: 1, updatedAt: Date.parse('2025-05-18T11:15:00Z') },
  'summer-circuit': { chapterId: 'ten-seconds', unit: 1, updatedAt: Date.parse('2025-05-17T12:40:00Z') },
}

export const kindById = (id) => kinds.find((kind) => kind.id === id)
export const pluginById = (id) => plugins.find((plugin) => plugin.id === id)
export const workById = (id) => works.find((work) => work.id === id)
export const isReadable = (work) => Boolean(kindById(work?.kind)?.units)
export const workTags = (work) => work.tags ?? []

export function chapterGroups(chapters) {
  const groups = new Map()
  chapters.forEach((chapter, index) => {
    const label = chapter.group ?? '全部'
    if (!groups.has(label)) groups.set(label, [])
    groups.get(label).push({ ...chapter, index })
  })
  return Array.from(groups, ([label, chapters]) => ({ label, chapters }))
}

export function readingPosition(work, chapters, { chapterId, unit }) {
  const kind = kindById(work.kind)
  const chapter = chapters.findIndex(({ id }) => id === chapterId)
  return chapter === -1 ? { cursor: null, label: '上次阅读的章节已失效' } : {
    cursor: chapter * kind.units + unit,
    label: `第 ${chapter + 1} 章 · 第 ${unit + 1} ${kind.unit}`,
  }
}

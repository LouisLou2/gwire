export const commonZh = {
  common: {
    showAll: "展开全部 ({{count}})",
    showLess: "收起",
    filterPlaceholder: "按关键字过滤...",
    showingCount: "{{shown}} / {{total}}",
    noMatches: "没有匹配项。",
    showDownstream: "展开 {{count}} 个下游任务",
    hideDownstream: "收起下游任务"
  },
  app: {
    loading: "正在加载依赖快照...",
    loadError: "加载依赖快照失败",
    retry: "重试"
  },
  surface: {
    navLabel: "一级工作面导航",
    architecture: "架构图",
    diagnostics: "静态诊断",
    liveRun: "运行剖析"
  },
  liveRun: {
    emptyTitle: "尚未录制实时执行轨迹",
    emptyDesc: "请先通过 gwire run 执行一次构建，以查看并发时间线与缓存失效根因剖析。",
    copyCommand: "复制命令",
    copied: "已复制",
    linkedSnapshot: "关联快照 {{sha}}",
    joinPartialBadge: "{{status}}（{{count}} 个未匹配）"
  },
  topbar: {
    commandPlaceholder: "搜索模块或 Task...",
    shortcutHint: "Ctrl+K",
    newQuery: "查询",
    newQueryTooltip: "打开路径 / 影响半径 / 对比查询",
    projectInfo: "快照信息",
    appearance: "界面与偏好设置",
    refresh: "刷新快照",
    refreshing: "同步中...",
    toggleLeftRail: "收起或展开左侧模块栏 Ctrl+\\",
    toggleInspector: "收起或展开右侧检查器 Ctrl+B",
    variant: "构建 Variant",
    gradle: "Gradle",
    extractor: "采集器",
    generated: "生成时间",
    requestedRoots: "请求根任务",
    hash: "输入哈希",
    switchSnapshot: "已缓存快照（{{count}}）",
    tracesCount: "{{count}} 条轨迹"
  },
  appearance: {
    title: "界面与偏好",
    theme: "主题模式",
    fontScale: "字体缩放",
    language: "语言",
    preferredIde: "首选 IDE"
  },
  stale: {
    message: "磁盘上的 Gradle 构建配置已变更 ({{current}} != {{snapshot}})，依赖图可能已过期。",
    action: "与 Gradle 同步（热缓存 ~3s / 冷启动 ~30s）",
    syncing: "正在运行 Gradle 静态采集..."
  }
} as const;

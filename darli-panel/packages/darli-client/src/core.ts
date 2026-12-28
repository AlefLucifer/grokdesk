/**
 * دارلی کلاینت — نقطهٔ ورود کتابخانه‌ای.
 *
 * فایل `cli.ts` رابط فرمانی است؛ اپ گرافیکی (`packages/darli-client-app`) همان
 * هسته را بدون فرایند میانه import می‌کند. نگه‌داشتنِ این فایل کوتاه و کامل
 * مهم است: هر چیزی که اپ لازم دارد باید از همین‌جا بیرون برود، وگرنه روزی
 * دو نسخهٔ منطق اتصال (CLI و GUI) از هم جدا می‌افتند — که دقیقاً همان چیزی است
 * که در یک کلاینت گره‌به‌گره فاجعه می‌سازد.
 */
export {
  parseLink,
  parseSubscription,
  decodeSubscription,
  describeNode,
  displayName,
  hasCjk,
  type NodeInfo,
} from './nodes.js'

export {
  statePath,
  emptyState,
  loadState,
  saveState,
  normalizeState,
  upsertPanel,
  removePanel,
  markSwitch,
  isHttpUrl,
} from './state.js'

export {
  subscriptionUrl,
  fetchSubscription,
  fetchQuota,
  mergeUsage,
  type SubFetchResult,
} from './http.js'

export {
  selectPanel,
  nextCheckMs,
  remainingRatio,
  isDrained,
  parseUserinfo,
  usageFromProbe,
  formatBytes,
  formatGB,
  formatCountdown,
  type ClientState,
  type PanelConfig,
  type PanelUsage,
  type Selection,
} from './quota.js'

export { probeNode, probeNodes, rankResults, type ProbeResult, type ProbeOptions } from './bench.js'

export { openTunnel, buildVlessHeader, buildTrojanHeader, parseInboundHeader, parseVlessStatus, type Tunnel, type TunnelTarget } from './tunnel.js'

export { startSocks5, startHttpProxy, type ProxyServer, type NodeResolver } from './proxy.js'

/**
 * برچسب فارسی گره‌ها.
 *
 * نام گره‌ها از اشتراکِ بالادست می‌آید و اپراتورهای چینی آن‌ها را چینی می‌نویسند.
 * رابط کاربر باید فارسی باشد، اما نام گره را هم نباید طوری بازنویسی کنیم که
 * کاربر نتواند بفهمد کدام گره است — پس واژگان و شهرهای رایج برگردانده می‌شوند و
 * هر کاراکتر شرق‌آسیاییِ باقی‌مانده حذف می‌گردد.
 */
import { describe, expect, it } from 'vitest'
import { displayName, hasCjk } from '../src/nodes'

const CJK_LEFT = /[\u3400-\u9fff\u3000-\u303f\uf900-\ufaff\uff00-\uffef\uac00-\ud7af]/

function node(name: string) {
  return { name, protocol: 'vless' as const, network: 'ws' } as never
}

describe('displayName — برچسب فارسی گره', () => {
  it('نام‌های چینیِ واقعی را بدون کاراکتر شرق‌آسیایی تحویل می‌دهد', () => {
    const names = [
      '官方优选IP 104.17.128.1 #1 WS',
      '美国|洛杉矶-剩余流量1024GB到期12月31日',
      '🇩🇪 法兰克福 原生解锁 0.1x',
      'NL|Amsterdam|三网回程移动',
      '新加坡01|0.8倍率',
      '日本东京软银IPLC',
      '剩余流量：18.5GB / 总量100GB',
    ]
    for (const name of names) {
      const label = displayName(node(name), 0)
      expect(label, name).not.toMatch(CJK_LEFT)
      expect(label.length, name).toBeGreaterThan(0)
    }
  })

  it('واژگان و شهرهای رایج را برمی‌گرداند', () => {
    expect(displayName(node('官方优选IP 172.67.0.1 #1 WS'), 0)).toContain('رسمی برگزیده')
    expect(displayName(node('伊朗|德黑兰|直连'), 1)).toContain('تهران')
    expect(displayName(node('美国|洛杉矶'), 2)).toContain('لس‌آنجلس')
    expect(displayName(node('新加坡01'), 3)).toContain('سنگاپور')
    expect(displayName(node('剩余流量1024GB'), 4)).toContain('باقی‌مانده حجم')
  })

  it('نام‌های لاتین را دست‌نخورده نگه می‌دارد', () => {
    expect(displayName(node('CF-Worker-01'), 0)).toBe('CF-Worker-01')
    expect(displayName(node('Amsterdam NL'), 0)).toBe('Amsterdam NL')
  })

  it('بی‌نام را با شمارهٔ گره و پروتکل پر می‌کند', () => {
    expect(displayName(node(''), 7)).toBe('گره 8 · vless/ws')
  })

  it('hasCjk فقط کاراکترهای شرق‌آسیایی را تشخیص می‌دهد', () => {
    expect(hasCjk('los angeles')).toBe(false)
    expect(hasCjk('美国')).toBe(true)
    expect(hasCjk('ＦＵＬＬ')).toBe(true)
  })
})

import { expect, test } from '@playwright/test'

test('dark surfaces retain readable text contrast', async ({ page }) => {
  await page.goto(process.env.BASE_PATH || '/')
  await page.getByRole('button', { name: 'Info' }).click()
  const surfaces = await page.evaluate(() => {
    function luminance(color: string) {
      const channels = color.match(/\d+/g)?.slice(0, 3).map(Number)
      if (!channels || channels.length !== 3) throw new Error(`Unexpected color: ${color}`)
      const linear = channels.map(channel => {
        const value = channel / 255
        return value <= 0.04045 ? value / 12.92 : ((value + 0.055) / 1.055) ** 2.4
      })
      return 0.2126 * linear[0] + 0.7152 * linear[1] + 0.0722 * linear[2]
    }
    return [':root', '.secondary', '.step', '.outside-meter', '.start', 'dialog'].map(selector => {
      const element = document.querySelector(selector)
      if (!element) throw new Error(`Missing surface: ${selector}`)
      const style = getComputedStyle(element)
      const background = luminance(style.backgroundColor)
      const foreground = luminance(style.color)
      return { selector, background, contrast: (Math.max(background, foreground) + 0.05) / (Math.min(background, foreground) + 0.05) }
    })
  })
  for (const surface of surfaces) {
    expect(surface.background, surface.selector).toBeLessThan(0.15)
    expect(surface.contrast, surface.selector).toBeGreaterThanOrEqual(4.5)
  }
})

import { expect, test, type Page } from '@playwright/test'

/**
 * 主链路 E2E：首页 → 实验列表 → 开始会话 → 推进步骤 → 诊断提问。
 *
 * <p>每次运行使用独立操作者身份，避免历史活跃会话阻断「开始实验」。
 * 依赖 dev Seeder 播种的 DEMO-MYSQL-01（3 个步骤，已发布）。
 */
const OPERATOR_ID = `e2e-student-${Date.now()}`

async function bootstrapOperator(page: Page) {
    await page.addInitScript((operatorId: string) => {
        localStorage.setItem('operatorId', operatorId)
        localStorage.setItem('operatorRole', 'STUDENT')
    }, OPERATOR_ID)
}

test('主链路：首页 → 实验列表 → 开始会话 → 推进步骤 → 诊断提问', async ({ page }) => {
    await bootstrapOperator(page)

    // 1. 首页（诊断工作台）
    await page.goto('/')
    await expect(page.getByRole('heading', { name: /Java 智能诊断与实验状态感知工作台/ })).toBeVisible()

    // 2. 实验列表
    await page.getByRole('link', { name: /实验任务与题库/ }).click()
    await expect(page).toHaveURL(/\/labs$/)
    await expect(page.getByRole('heading', { name: '实验列表' })).toBeVisible()

    // 3. 实验详情并开始会话
    const labLink = page.getByRole('link', { name: 'MySQL 入门实验' })
    await expect(labLink).toBeVisible()
    await labLink.click()
    await expect(page).toHaveURL(/\/labs\/DEMO-MYSQL-01$/)
    await expect(page.getByRole('heading', { name: 'MySQL 入门实验' })).toBeVisible()

    const startButton = page.getByRole('button', { name: '开始实验' })
    await expect(startButton).toBeEnabled()
    await startButton.click()

    // 4. 会话详情：推进一个步骤
    await expect(page).toHaveURL(/\/sessions\/[^/]+$/)
    const stepOne = page.locator('p', { hasText: '当前步骤: 1/3' })
    await expect(stepOne).toBeVisible()

    await page.getByRole('button', { name: '完成当前步骤' }).click()
    await expect(page.locator('p', { hasText: '当前步骤: 2/3' })).toBeVisible()

    // 5. 回到诊断工作台完成一次流式问答
    await page.getByRole('link', { name: /Java 智能诊断工作台/ }).click()
    await expect(page).toHaveURL(/\/$/)

    await page.getByRole('button', { name: /NPE 空指针与源码定位/ }).click()
    await page.getByRole('button', { name: /开始智能感知与诊断/ }).click()

    await expect(page.getByText('安全护栏校验')).toBeVisible({ timeout: 60_000 })
    await expect(page.getByText(/置信度:/)).toBeVisible()
})
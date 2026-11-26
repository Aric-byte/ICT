import { defineConfig, devices } from '@playwright/test'

/**
 * E2E 配置。
 *
 * <p>后端需独立启动（推荐 `CLOUDLAB_DIAGNOSIS_PROVIDER_TYPE=NONE`，禁止测试发起真实外网模型请求）；
 * 前端 dev server 由 webServer 自动拉起，已存在时复用。
 */
export default defineConfig({
    testDir: './e2e',
    timeout: 90_000,
    expect: { timeout: 20_000 },
    fullyParallel: false,
    workers: 1,
    retries: 0,
    reporter: [['list']],
    use: {
        baseURL: 'http://localhost:5173',
        trace: 'retain-on-failure',
        screenshot: 'only-on-failure',
    },
    webServer: {
        command: 'npm run dev -- --port 5173 --strictPort',
        url: 'http://localhost:5173',
        reuseExistingServer: true,
        timeout: 120_000,
    },
    projects: [{ name: 'chromium', use: { ...devices['Desktop Chrome'] } }],
})
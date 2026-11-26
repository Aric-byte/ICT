# M-01 执行报告：接入华为云 Redis（诊断限流 + 知识热点缓存，带本地降级）

> 对应文档：`docs/codearts-handoff-guide.md` 任务 M-01
> 证据画廊：`docs/codearts-evidence.md`
> 执行时间：2026-11-26
> 结论：**代码、单元测试、上线前收敛与全量门禁全部通过（31 个测试套件 / 149 个后端测试 / 0 失败）**

---

## 1. 验收清单

- [x] `backend/pom.xml` 引入 `spring-boot-starter-data-redis`
- [x] `application.yml` 通过 `REDIS_HOST / REDIS_PORT / REDIS_PASSWORD` 注入连接，支持 `cloudlab.redis.enabled` 总开关
- [x] 诊断接口限流：`POST /api/v1/diagnosis/questions` 与 `/questions/stream`，按操作者 ID，Key 前缀 `cloudlab:diagnosis:ratelimit:{operatorId}` 且设置 TTL
- [x] 热点知识卡片缓存：Key 前缀 `cloudlab:knowledge:search:{sha256}`，TTL 默认 5 分钟（300 秒）
- [x] 卡片状态更新时通过 `SCAN` 分批失效热点搜索缓存（`KnowledgeCardService#updateStatus` → `evictAll`）
- [x] Redis 未启用 / 连接异常时自动降级为有界进程内限流（默认上限 10000）与直查数据库，接口不返回 500
- [x] 现有测试无需外部 Redis 即可全部通过（`SUITES=31 TESTS=149 FAILURES=0 ERRORS=0 SKIPPED=0`）
- [x] `mvn spotless:apply` + `scripts/presubmit.ps1` 全绿

---

## 2. 改动清单

### 修改（10 个已跟踪文件，另含 `docs/codearts-evidence.md` 索引）
| 文件 | 说明 |
| --- | --- |
| `backend/pom.xml` | 新增 `spring-boot-starter-data-redis` |
| `backend/src/main/resources/application.yml` | Redis 连接、总开关、限流窗口、缓存 TTL、本地窗口上限、按开关注册健康检查 |
| `backend/src/main/java/com/cloudlabcopilot/common/response/ErrorCode.java` | 新增 `DIAGNOSIS_RATE_LIMITED(429)` |
| `backend/src/main/java/com/cloudlabcopilot/common/exception/GlobalExceptionHandler.java` | 限流异常 `DIAGNOSIS_RATE_LIMITED` 对外返回 HTTP 429 状态码 |
| `backend/src/main/java/com/cloudlabcopilot/diagnosis/api/DiagnosisController.java` | 同步接口限流抛 429；流式接口超限先发 `stream_version` 首帧再发 `error` 事件 |
| `backend/src/main/java/com/cloudlabcopilot/knowledge/infrastructure/adapter/KnowledgeCardQueryAdapter.java` | 查询前读缓存、未命中回源并回填 |
| `backend/src/main/java/com/cloudlabcopilot/knowledge/application/KnowledgeCardService.java` | 卡片状态更新后失效搜索缓存 |
| `backend/src/test/java/.../KnowledgeCardQueryAdapterTest.java` | 适配新构造参数，新增缓存命中/未命中用例 |
| `.env.example` | 补齐 Redis 开关与限流/缓存参数占位符 |
| `README.md` | 同步华为云 DCS Redis 7 能力、降级/多副本口径及证据文档入口 |

### 新增
| 文件 | 说明 |
| --- | --- |
| `config/RedisIntegrationProperties.java` | `cloudlab.redis.*` 配置绑定（含 `localWindowMaxEntries`） |
| `diagnosis/domain/port/DiagnosisRateLimitPort.java` | 限流领域端口 |
| `diagnosis/application/DiagnosisRateLimitGuard.java` | 限流守卫，统一映射 429 错误码 |
| `diagnosis/infrastructure/adapter/RedisDiagnosisRateLimitAdapter.java` | Redis 固定窗口计数 + TTL，异常/关闭时回落有界进程内计数，含 `operatorId` 128 字符截断与 `MeterRegistry` 指标 |
| `knowledge/domain/port/KnowledgeSearchCachePort.java` | 搜索缓存领域端口 |
| `knowledge/infrastructure/adapter/RedisKnowledgeSearchCacheAdapter.java` | 搜索缓存读写与 `SCAN` 分批失效，容忍未知字段，含 `MeterRegistry` 指标与脱敏告警日志 |

### 新增测试
| 文件 | 覆盖场景 |
| --- | --- |
| `RedisDiagnosisRateLimitAdapterTest` | Redis 正常命中放行/拒绝；Redis 异常自动降级；`operatorId` 归一化与截断；本地窗口容量上限淘汰 |
| `DiagnosisRateLimitGuardTest` | 限流触发返回 429 / `DIAGNOSIS_RATE_LIMITED` |
| `RedisKnowledgeSearchCacheAdapterTest` | 缓存正常命中、5 分钟 TTL、未知字段容错、异常降级、`SCAN` 按前缀失效、总开关关闭不访问 Redis |
| `KnowledgeCardStatusCacheEvictionTest` | 状态更新触发缓存失效 |
| `KnowledgeCardQueryAdapterTest`（增强） | 缓存命中不查库；缓存未命中回源并回填 |

---

## 3. 关键实现与收敛要点

1. **限流与 HTTP/SSE 契约**：`StringRedisTemplate.opsForValue().increment` 计数并首次设 TTL；同步接口超限经 `GlobalExceptionHandler` 返回真实 HTTP 429，流式接口超限先发 `stream_version` 再发 `error` 事件并结束流。
2. **有界降级与安全日志**：`cloudlab.redis.enabled=false` 或 Redis 异常时回退到带过期惰性清理及容量上限（默认 10000）的 `ConcurrentHashMap`；日志只输出异常类名与摘要，不打印密码/连接串/完整关键词。
3. **非阻塞缓存失效**：`evictAll` 使用 `SCAN` 游标分批 `DEL`（每批 ≤ 500，最多 200 轮迭代），避免 `KEYS` 阻塞单线程。
4. **架构合规**：限流与缓存均通过 `domain/port` 隔离，`ArchitectureTest` 三条分层规则零豁免通过。

---

## 4. 真实门禁与证据索引

完整终端原文见 `docs/m01-evidence/presubmit.log`：

```text
=== [PRESUBMIT] Secrets Guard ===            PASSED
=== [PRESUBMIT] Spotless Format Check ===    PASSED
=== [PRESUBMIT] Compile ===                  PASSED
=== [PRESUBMIT] Backend Tests ===            PASSED
=== [PRESUBMIT] Frontend Lint ===            PASSED
=== [PRESUBMIT] Frontend Build ===           PASSED
ALL PRESUBMIT GATES PASSED.
```

- Surefire 汇总：`SUITES=31  TESTS=149  FAILURES=0  ERRORS=0  SKIPPED=0`
- 图文证据总览见：`docs/codearts-evidence.md`（对应截图归档在工作区外 `competition-materials/screenshots/M-01/`）

---

## 5. 未完成 / 待确认

- 本机未启动 DCS Redis，M-01 验证“Redis 已接入 + 不可用时自动降级”；真实华为云 Redis/RDS 连通性验证归属 **M-02**（需华为云账号、代金券、目标地域与规格确认）。

# 门禁证据 · B0 基线固化与工作区净化

> 对应任务组：`tasks.md` 组 1（1.1～1.4）
> 证据纪律：本文件记录的门禁输出必须为终端原文，禁止手写"已通过"。

## 1. 元信息

| 项 | 取值 |
|---|---|
| CL 编号 | B0 |
| 基线 commit | `360aa28790c734f5ec546346857c8ad179610011` |
| 采集时间 | 2026-11-24 08:57:10（Asia/Shanghai） |
| JDK | 17.0.12（Oracle JDK，`C:\Program Files\Java\jdk-17`） |
| Maven | Apache Maven 3.9.16（`~/.m2/wrapper/dists/apache-maven-3.9.16-bin/.../bin/mvn.cmd`，未加入 PATH） |
| Node | v22.16.0 |
| PostgreSQL | `localhost:5432` LISTENING（PID 9344）；`pg_isready` 不在 PATH，改用端口监听判定 |
| OS | Windows 11 + git-bash（MINGW64） |

### 1.1 采集命令与结果

```text
$ git rev-parse HEAD
360aa28790c734f5ec546346857c8ad179610011

$ git ls-files .env .run .idea
（空输出）

$ git status --porcelain
 M .gitignore
D  ".run/All (Backend + Frontend).run.xml"
D  ".run/Backend (CloudLabApplication).run.xml"
D  ".run/Frontend (npm dev).run.xml"
 M backend/src/main/java/com/cloudlabcopilot/diagnosis/api/DiagnosisController.java
 M backend/src/main/java/com/cloudlabcopilot/diagnosis/application/DiagnosisService.java
 M backend/src/main/java/com/cloudlabcopilot/diagnosis/domain/port/ChatProviderPort.java
 M backend/src/main/java/com/cloudlabcopilot/diagnosis/infrastructure/config/DiagnosisProperties.java
 M backend/src/main/java/com/cloudlabcopilot/diagnosis/infrastructure/provider/MaasChatProvider.java
 M backend/src/main/resources/application.yml
?? AGENTS.md
?? backend/src/test/java/com/cloudlabcopilot/ArchitectureTest.java
?? scripts/presubmit.ps1
?? scripts/presubmit.sh
```

结论：
- `.env` / `.run` / `.idea` 均未被版本跟踪（AC-03 前置条件成立）；
- 工作区改动共 14 项：治理交付物 5 项（`AGENTS.md`、两个门禁脚本、`ArchitectureTest`、`.gitignore`）+ `.run` 取消跟踪 3 项 + 既有业务改动 6 项（diagnosis MaaS 能力增强）。

## 2. 改动清单（B0）

| 类型 | 文件 |
|---|---|
| 新增 | `docs/gate-verdict-b0.md` |
| 提交（治理基线 commit） | `AGENTS.md`、`scripts/presubmit.ps1`、`scripts/presubmit.sh`、`backend/src/test/java/com/cloudlabcopilot/ArchitectureTest.java`、`.gitignore`、`.run/` 三个 xml 取消跟踪 |
| 提交（独立业务 commit） | `DiagnosisController.java`、`DiagnosisService.java`、`ChatProviderPort.java`、`DiagnosisProperties.java`、`MaasChatProvider.java`、`application.yml` |
| 仅阅读未改 | `backend/pom.xml`、`frontend/**`、`db/migration/**` |

## 3. 门禁原文（1.3 预期红基线）

> 待 1.3 执行后追加；本节必须保留 `spotless:check` 与 `mvn test` 的原始输出与退出码。

```text
（执行后回填）
```

## 4. 失败与恢复

> 待 1.3 执行后回填。

## 5. 残余风险与冻结声明

- **回滚锚点**：基线 commit `360aa28790c734f5ec546346857c8ad179610011`；治理基线 commit 与业务 commit 的 SHA 在 1.2 完成后回填。
- **冻结声明**：组 3（Spotless 格式基线）执行期间禁止任何业务代码提交，确保格式 diff 归属唯一。
- **凭据风险（未闭环）**：`.run/Backend (CloudLabApplication).run.xml` 历史上曾含明文数据库密码且曾被跟踪，历史提交可能仍可检索；**需用户轮换数据库密码**，是否改写 git 历史须用户明确授权，Agent 不执行。
- **待确认项**：任务 2.5（未跟踪文件凭据预检）按设计默认"告警不阻断"纳入；任务 6.4（AC-01～AC-13 追加验收矩阵）按默认纳入。若用户否决，将在 7.5 登记为 `SKIPPED`。
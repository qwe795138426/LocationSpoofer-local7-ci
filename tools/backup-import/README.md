# 本地备份导入 · 离线 JVM 回归

从仓库根目录运行：

```bash
./tools/backup-import/run.sh
```

成功时 JUnit 4 输出 `OK (35 tests)`。脚本只编译一次，串行执行，不调用 Gradle、网络、模拟器或设备。只用合成输入，不接受备份文件路径。编译结果和 SQLite JDBC 临时文件放在 `mktemp -d` 创建的私有目录，退出时清理；可用 `TMPDIR` 指定可写、允许加载本机库的临时目录。

## 本地前置条件

- Bash、awk、mktemp、完整 JDK 17+（含 `java`、`javap`，本次验证用 JDK 21）。优先使用 `JAVA_HOME`，其次为 PATH。二者均无时只接受 Gradle `jdks` 和用户数据目录 `*/jdk` 中唯一的本地候选；多 JDK 环境请显式指定 `JAVA_HOME`。
- 使用 `${GRADLE_USER_HOME:-$HOME/.gradle}/caches/modules-2/files-2.1` 已有的 JAR。版本及坐标集中列在 `run.sh`，包括独立 Kotlin 编译器及序列化插件 2.3.21、Room 注解、JUnit 和 SQLite JDBC。**不会自动补齐缓存**，缺少时列出所缺坐标并退出。没有新增 Gradle 依赖，离线编译器也不代表 Android 工程工具链。

## 覆盖范围

| 数量 | 来源 | 验证内容 |
|---:|---|---|
| 12 | 直接编译 `core-data/src/test` 的 `BackupReaderTest`、`LocationSpooferDataPackageTest` | 新旧格式、坐标范围、空输入、导出与密钥契约 |
| 14 | `tests/CallerTest.kt` | 混合损坏时保留有效行、已有偏好损坏保护、事务期间编辑与重新校验、第二条插入失败、跨表回滚、正常合并、分类选择 |
| 9 | `tests/BoundaryTest.kt` | 取消传播、事务和偏好提交边界、失败回调、偏好单次提交 |

`run.sh` 从工作树 `MainViewModelDataIO.kt` 按函数名提取三个导入扩展函数（以顶格 `}` 结束），并编译真实读取器、数据模型、DAO 默认方法、设置仓库及管理器。函数边界变更时请同步检查提取规则。`javap` 单独检查批量方法的 `@Transaction`，防止替身仍包事务而生产注解已删除。

`fixtures/` 只在该脚本的类路径中。SQLite 使用内存库的两张简化表，代理手动处理事务和 SQL；偏好以两份内存快照区分可见值与模拟落盘值。协程使用真实 Job 和 `Unconfined`，不验证线程切换。以上均不是 Room 生成代码、Android 文件持久化或生命周期验证。详见[分支清单与 Android 集成验证计划](../../docs/backup-import-integration.md)。

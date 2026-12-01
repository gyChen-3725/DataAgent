# BIRD 评测协议与重测方案

更新时间：2026-12-01

## 当前实施：DataAgent 接入 Mini-Dev SQLite

本阶段参照 Ask RITA 的 agentic 路线：读 Mini-Dev 题目，给 DataAgent 的
`/bird/eval/question` 传 question、evidence 和对应数据库路径；保存逐题 SQL；离线按
strict EX 评分，并输出难度、数据库和失败明细。当前只实施这一项。

之所以选 SQLite：用户已有的 `E:\Projects\IDEAProjects\BIRD\dev_20240627` 包含
11 个 SQLite 数据库；Ask RITA 的公开 BIRD 路线也是 Mini-Dev SQLite。DataAgent 的业务
MySQL 数据源仍用于应用本身。官方 Mini-Dev 另有 MySQL、PostgreSQL 方言数据和对应金标；
在 MySQL 上执行 SQLite 金标会改变方言及评分口径，不能当成同一轮 Mini-Dev SQLite 成绩。

数据源为官方 `birdsql/bird_mini_dev` 的 `mini_dev_sqlite`，本地保存于
`data/bird/mini-dev/data/mini_dev_sqlite.jsonl`，SHA-256：
`926af2a0d1b47e5d0d15a7aa8a34d4721007f4550a881555b6a89496b54a2606`。
当前文件 500 题、11 个数据库，难度标签为 simple 8、moderate 32、challenging 460；
与 Ask RITA 2026 年 3 月报告的标签分布不同，因此不能直接比较分难度成绩。
题目数据和新运行结果保存在本机，不纳入 Git。

2026-12-01 的首次批跑在 102 题后停止，已有预测保留在原 run directory，仅作诊断。
该批跑出现 9 次最终输出 JSON 解析失败、2 次重复 HTTP 超时。当前实现改用纯 SQL
最终输出，客户端超时不再重复提交题目，`verifySql` 仅向 Agent 展示前 100 行及
实际总行数；最终 SQL 的离线 EX 评分仍执行完整查询。应用日志写入
`logs/dataagent.log`，并按 `questionId` 记录工具调用。修改后的评测须创建新的 run
directory，不与旧预测混合或续跑。

在仓库根目录运行数据预检，不会调用模型：

```powershell
python scripts/bird_eval_runner.py --suite mini-dev --check-data
```

启动本地 `dev` 服务并配置真实 `DEEPSEEK_API_KEY` 后，可先运行 3 题检查端到端协议：

```powershell
python scripts/bird_eval_runner.py --suite mini-dev --db-filter california_schools --max-questions 3 --model-label deepseek-v4-flash --run-label smoke
```

正式 500 题运行：

```powershell
python scripts/bird_eval_runner.py --suite mini-dev --model-label deepseek-v4-flash --run-label mini-dev-sqlite
```

每次默认写入独立的 `scripts/report/runs/<时间戳>/`，包含 `manifest.json`、
`predictions.jsonl`、`predictions.official.json`、`gold.official.sql`、
`evaluation_report.json` 和逐题
`predictions.report.md`。正式报告须标明实际模型快照；若供应商只提供可漂移别名，应注明。
中断后用相同参数加 `--output <原 predictions.jsonl 路径> --resume` 续跑。
重新评分可在相同的 `--suite`、`--db-filter`、`--max-questions` 设置下使用
`--output <路径> --evaluate-only`。正式对外引用 EX 前，还应以官方
`evaluation/evaluation_ex.py` 对 `predictions.official.json` 复算。完整 500 题的复算命令：

```powershell
$runDir = 'E:\Projects\IDEAProjects\DataAgent\scripts\report\runs\<实际运行目录>'
python E:\GitHubLocalRepository\mini_dev\evaluation\evaluation_ex.py `
  --predicted_sql_path "$runDir\predictions.official.json" `
  --ground_truth_path "$runDir\gold.official.sql" `
  --db_root_path 'E:/Projects/IDEAProjects/BIRD/dev_20240627/dev_databases/' `
  --diff_json_path 'E:\Projects\IDEAProjects\DataAgent\data\bird\mini-dev\data\mini_dev_sqlite.jsonl' `
  --sql_dialect SQLite --num_cpus 1 --meta_time_out 30 `
  --output_log_path "$runDir\official_ex.log"
```

官方脚本依赖其项目的 Python 包；这里只提供兼容格式，不把本地自实现 EX 当作官方脚本运行结果。

本阶段不运行模块消融，也不接入 BIRD-Interact。

## 1. 先区分三个不可混用的评测集

| 评测集 | 规模 | 用途 | 本项目如何使用 |
| --- | ---: | --- | --- |
| BIRD 1.0 Dev | 1,534 题，11 个 SQLite 数据库 | 完整公开 Dev 评测；与旧论文、旧 AgentX 报告做同口径回归 | 本项目主评测，标记为 `bird-v1-full-dev` |
| BIRD Mini-Dev 2026 | 同一批 500 个 question ID，SQLite/MySQL/PostgreSQL 各 500 条 | 独立的轻量、人工复核、多方言对标 | 补充评测，不替代完整 Dev |
| BIRD Test | 隐藏测试集 | 官方 leaderboard 最终成绩 | 本地不能自行打分，需按官方流程提交 |

BIRD-CRITIC、BIRD-Interact、LiveSQLBench 和 BIRD 2.0 是不同任务，分数不得写成
“BIRD SQL EX”。旧版 Mini-Dev 结果也不得与 2026-10-28 更新后的 Mini-Dev 排名直接比较。

## 2. 官方 2026 Mini-Dev 协议

官方当前数据集为 `birdsql/bird_mini_dev`：

- SQLite、MySQL、PostgreSQL 各 500 题，question ID 均为 0–499；
- 三个方言的问题和 evidence 对齐，gold SQL 按方言分别提供；
- baseline 必须把 `baseline_inference/mini_dev_<dialect>.jsonl` 每行的 `prompt`
  原样作为模型输入，gold `SQL` 只用于离线评分；
- 主指标是 strict Execution Accuracy（EX）：分别执行预测 SQL 与 gold SQL，比较
  `set(predicted_rows) == set(gold_rows)`；列顺序和值必须一致，行顺序和重复行数不计；
- 单题异常、超时、空 SQL 均计 0 分；官方示例 evaluator 的默认 SQL 超时为 30 秒；
- Overall 是三个方言共 1,500 个答案的 EX，也等于三个方言 EX 的算术平均；
- R-VES 和 Soft-F1 可以作为补充指标，但不能替代 headline EX。R-VES 对运行环境敏感，
  官方建议增加超时并重复 5 次；
- evidence 属于官方的 oracle knowledge 输入。使用与否必须在报告中明确；不能把
  “使用 evidence”的成绩与 no-oracle 成绩混称为同一设置。

## 3. 主流 Text-to-SQL/Data Agent 的共同做法

公开高分系统虽然结构不同，但基本都不再是“一次提示直接输出 SQL”：

| 系统 | 关键流程 | 对本项目的启示 |
| --- | --- | --- |
| MAC-SQL | Selector 做 schema 裁剪，Decomposer 分解问题，Refiner 根据执行错误修 SQL | schema linking、复杂题分解、执行反馈要分阶段记录 |
| CHESS | 信息/值检索、schema selector、候选生成与迭代修正、自然语言 unit tests | 值检索和候选验证有效，但必须公开调用预算与候选数 |
| OpenSearch-SQL | preprocessing、extraction、generation、refinement、alignment；动态 few-shot；self-consistency vote | 单候选和投票成绩应分开，不能只报最优配置 |
| XiYan-SQL | M-Schema/schema filter、多生成器候选、执行反馈 self-refine、候选选择 | 本项目的 M-Schema + verifySql 路线合理，但要记录每题执行/修正轮次 |
| Alpha-SQL | MCTS 搜索；schema/value/revision 等动作；自监督 reward；多 rollout 后选择候选 | 搜索预算会显著影响成绩，轮次/rollout 是评测设置的一部分 |
| 2026 Mini-Dev 当前高分公开实现 | 官方固定 prompt；执行失败最多修复 3 次；空结果额外复核 1 次；最后用官方 EX evaluator | execution-guided repair 合法，但必须作为 agentic 配置单列，不能冒充 fixed-prompt baseline |

因此，不能只报一个“BIRD 分数”。至少要同时说明模型、数据版本、方言、是否使用
evidence、schema/值访问能力、SQL 执行反馈、最大 LLM 轮次、候选数/投票方式、重试策略和
最终 evaluator。

## 4. 本项目应跑的三条轨道

### A. BIRD 1.0 Full Dev DataAgent 重测（主结果）

目的：在与仓库旧 AgentX 报告相同的 1,534 题 SQLite Dev 上，重测当前 AgentScope
框架和当前模型。

- 使用与旧报告一致的 `dev_20240627`、11 个 SQLite 数据库和 official strict EX；
- 输入 question + 官方 evidence，允许当前 DataAgent 的 schema/值探索和只读 SQL 验证；
- 保存逐 question ID 结果，与旧 AgentX 预测配对比较；
- 同时报告总体、难度、数据库、生成失败、执行失败、延迟和调用预算；
- 这是本项目新的 headline 本地 Dev 成绩，但不能冒充隐藏 BIRD Test 分数。

### B. Mini-Dev 2026 fixed-prompt 与 agentic 补充评测

Mini-Dev 用于确认当前模型在人工复核后的新题和多方言环境中的表现，并提供成本更低、
迭代更快的补充信号。它有独立 leaderboard，不能替代或覆盖 Full Dev 分数。

#### B1. Fixed-prompt model baseline

本轮架构升级直接引用官方 DeepSeek-V4.1-Flash 的 Mini-Dev SQLite 基线 **61.00% EX**。下列步骤保留作复现协议，本轮预算用于工作流评测。模型快照与比较口径见 [DataAgent 工作流架构升级设计](data-agent-workflow.md)。

目的：只看当前底座模型，不混入 AgentScope 工具链收益。

- 输入：官方 `baseline_inference` 中的原始 `prompt`；
- 每题一次生成，temperature 0；
- 不提供 DB 工具、不做执行修复、不做空结果复核；
- 用官方 evaluator 评分；
- 结果与官方 fixed-prompt baseline 表对比。

当前 `/bird/eval/baseline` 使用了本项目自定义 prompt 和自定义 M-Schema，不能称作官方
fixed-prompt baseline；它可作为内部 ablation，但必须另列。

#### B2. DataAgent agentic evaluation

目的：测当前 AgentScope DataAgent 的真实 text-to-SQL 能力。

- 输入：question + 官方 evidence；
- 允许 `listTables`、`describeTables`、只读 SQL 验证；
- 不允许读取 gold SQL、gold 执行结果或其他题目的答案；
- 当前配置为单 Agent、temperature 0、最多 50 iter；
- 每题只提交最终 SQL，离线用官方 strict EX 评分；
- 同时报告生成成功率、执行有效率、平均/中位/p95 延迟、工具调用数、LLM 调用数和 token；
- SQLite 500 是 Mini-Dev 第一阶段。只有完成 SQLite/MySQL/PostgreSQL 三套各 500 题后，才能报
  2026 Mini-Dev Overall。

### C. BIRD Test（如需官方 leaderboard）

隐藏 Test 无法在本地自行评分。完成 Full Dev 和 Mini-Dev 后，若需要官方 leaderboard 成绩，
再按 BIRD 官方提交流程提交预测或代码；报告中不得把本地 Dev EX 写成 Test EX。

## 5. 公平重测的运行约束

1. 每次运行使用全新的 run directory，不得默认续用 `scripts/report/pred.jsonl`。
2. 只有显式 `--resume` 才能续跑；续跑前必须校验 dataset SHA-256、endpoint、model、prompt
   hash、git commit 和关键配置全部一致。
3. 记录模型的精确名称/版本与服务商；`deepseek-v4-flash` 这类可漂移别名不足以复现，
   若服务商没有版本快照，报告中要注明这一限制。
4. infrastructure retry 与 model retry 分开计数。网络失败可重试；空 SQL、SQL 错误或空结果
   的再次生成属于 agent 策略，必须记录并受固定预算约束。
5. 先冻结代码和 prompt，再跑全量。调参只在独立 development subset 上完成，不能看完整
   500 题的 gold/错题后继续调参再把同一集合称为无偏测试。
6. 预测文件保存 question ID、db ID、最终 SQL、错误、耗时、尝试次数和轨迹引用；gold SQL
   不进入模型上下文。
7. 正式分数用官方 evaluator 复算。本地增强报告可以附错误分析，但不能改变官方 EX 语义。

## 6. 当前仓库审计结论

当前 agentic 方向与主流做法一致：M-Schema/数据库描述、示例值、schema 工具以及执行反馈
均是公开系统常用组件；官方 evidence 也已正确传入。

本轮已经修正：

- runner 同时支持旧 JSON 与 2026 SQLite JSONL，并允许显式指定 dataset/database 路径；
- 每次默认创建独立 run directory；只有显式 `--resume` 且 manifest 一致时才续跑；
- manifest 记录 dataset SHA-256、模型标签、agent source hash、git commit、endpoint 与预算；
- blank SQL 重跑预算默认归零；若显式开启，会在 prediction 和报告中记录尝试次数；
- 自动导出 BIRD 官方 prediction JSON 和 gold SQL 格式，并以官方默认的 30 秒 SQL timeout 评分；
- 动态 SQL 验证连接以 SQLite 驱动只读模式打开，并设置 30 秒查询超时。

正式重测前仍需修正或补齐：

- 当前 Java BIRD 工具链只支持 SQLite，不能直接计算 2026 三方言 Overall；
- 当前自实现 EX 在 SQLite 上与官方的集合比较逻辑一致，但正式报告仍应输出官方格式并由
  官方脚本二次复算。

## 7. 当前执行顺序

1. 预检 Mini-Dev SQLite 500 题和本地 11 个数据库。
2. 用小批量题检查 DataAgent 服务端到端调用、预测保存和评分。
3. 在模型服务可用且配置冻结后运行 SQLite 500 题，并用官方 evaluator 复算。
4. 后续阶段等待用户单独指令。

## 8. 主要依据

- BIRD 官方主页与 leaderboard：https://bird-bench.github.io/
- BIRD Mini-Dev 官方仓库：https://github.com/bird-bench/mini_dev
- 2026 Mini-Dev 数据卡：https://huggingface.co/datasets/birdsql/bird_mini_dev
- 官方 EX evaluator：https://github.com/bird-bench/mini_dev/blob/main/evaluation/evaluation_ex.py
- BIRD 原始论文：https://proceedings.neurips.cc/paper_files/paper/2023/file/83fc8fab1710363050bbd1d4b8cc0021-Paper-Datasets_and_Benchmarks.pdf
- MAC-SQL：https://arxiv.org/abs/2312.11242
- CHESS：https://arxiv.org/abs/2405.16755
- OpenSearch-SQL：https://arxiv.org/abs/2502.14913
- XiYan-SQL：https://arxiv.org/abs/2507.04701
- Alpha-SQL：https://arxiv.org/abs/2502.17248
- BIRD annotation audit：https://arxiv.org/abs/2601.08778

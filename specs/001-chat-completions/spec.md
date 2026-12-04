# 001：单模型非流式 Chat Completions

状态：规格与验收用例已细化；技术方案、测试代码和业务实现尚未开始。

日期：2026-12-04。本功能建立首条参考实现，不代表整个首版完成。

## 来源 PRD

- [首版 PRD](../../docs/product.md)：PRD-001、PRD-006、PRD-007，以及 PRD-008 的参数校验、上游失败、超时与凭据保护部分。
- 用户已确认 PRD 符合预期；沿用本机自用、DeepSeek 官方 API、仅 Chat Completions 的决定。
- 本文把已有建议落实为当前功能的技术默认值，不增加新的产品能力；尚需方案论证的内容见文末。

## 目标与范围

使用者通过网关地址、独立网关密钥和配置的模型 ID，完成单轮及多轮文本问答。当前只配置一条模型映射，用模拟上游验证完整 HTTP 链路，并为真实 DeepSeek 冒烟提供入口。

本功能包含：配置校验、网关鉴权、非流式文本请求、模型映射、上游调用、响应规范化、错误映射、超时与资源释放、最小运行说明。

本功能暂不包含：`GET /v1/models`、多个模型选择、`stream=true`、函数工具调用、思考模式、多模态、Responses、重试、回退或会话存储。模型列表与选择在 PRD 队列第 2 项细化，流式和工具在后续用例完成，仍为首版必需能力。

非流式阶段以总时限保证请求有界；客户端断开后的主动感知与及时取消需要结合流式链路设计另行验收。本功能通过不能宣称 PRD-008 的取消能力已全部完成。

## 接口契约

### 配置与身份边界

- 启动必需配置：网关密钥、网关模型 ID、上游模型 ID、上游地址和上游密钥；缺失、空白或非法地址时启动失败，错误只指出配置项，不打印值。
- 真实上游为 `https://api.deepseek.com`，请求路径为 `/chat/completions`；模拟上游可在测试配置中使用本机 HTTP 地址。上游地址只来自服务端配置，客户端不能覆盖。
- 客户端通过 `Authorization: Bearer <网关密钥>` 访问。缺失、重复、格式错误或值不匹配均返回 401；鉴权先于请求体解析与模型校验。
- 访问上游时由网关设置上游密钥，不转发客户端的 Authorization、Cookie 或其他任意请求头。密钥通过本地环境注入；具体配置名称与绑定方式由技术方案确定。

### 请求

端点为 `POST /v1/chat/completions`，请求与成功响应均使用 `application/json`，允许带 charset 参数。请求是一个 JSON 对象，不做字符串到数字、浮点到整数或 null 到原始类型默认值的隐式转换。

| 字段 | 当前支持范围 | 缺省与校验 |
| --- | --- | --- |
| `model` | 非空字符串，精确匹配配置的网关模型 ID | 必填；未知 ID 返回 404，不调用上游 |
| `messages` | 至少一项的数组 | 必填；保持消息顺序与内容，不由网关补充或保存会话历史 |
| `messages[].role` | `system`、`user`、`assistant` | 必填；其他角色在本功能中返回 400 |
| `messages[].content` | 字符串，包括空字符串和中文 | 必填；缺失/null/非字符串标量为 invalid_request，数组内容块为 unsupported_parameter，不自动拼接 |
| `stream` | `false` | 缺省或 null 按 false；true 返回 400 `unsupported_parameter` |
| `temperature` | 数值，0 至 2，含边界 | 缺省或 null 不传给上游；不在网关补采样默认值 |
| `top_p` | 数值，大于 0 且不大于 1 | 缺省或 null 不传；具体采样效果由上游模型决定 |
| `max_tokens` | 整数，1 至 393216 | 缺省或 null 不传；模型上下文限制仍由上游校验 |

除表中字段外，当前请求及每条消息中的其他字段均返回 400 `unsupported_parameter`，包括 `tools`、`tool_choice`、`name`、`n`、`max_completion_tokens`、`reasoning_effort`、`thinking` 和客户端提供的上游地址。字段存在且为 null 也不视为支持，不静默丢弃不支持参数。

映射成功后，上游请求使用配置的上游模型 ID，携带原有消息与支持的可选参数，并显式设置 `stream=false` 和 `thinking={"type":"disabled"}`。这是本功能选择的非思考模式；该上游扩展不成为对外 Chat Completions 必填字段。

请求示例（`chat-default` 是测试用网关模型 ID）：

```json
{
  "model": "chat-default",
  "messages": [{"role": "user", "content": "你好"}],
  "stream": false,
  "max_tokens": 32
}
```

### 成功响应

上游返回 200 且满足下列结构时，网关返回 200：

- `id` 为非空字符串，`object` 为 `chat.completion`，`created` 为非负整数；保留上游值。
- 上游 `model` 为非空字符串；对客户端输出请求使用的网关模型 ID，保持配置别名一致。
- `choices` 恰有一项，`index=0`、`message.role=assistant`。`message.content` 为字符串；仅当结束原因为 `content_filter` 时允许 null。
- `finish_reason` 支持 `stop`、`length`、`content_filter` 并原样保留，不能把被截断或过滤的回答改成正常结束。其他结束原因或当前不支持的工具响应返回 502。
- 可选 `usage` 缺失或 null 时省略，不补造用量；存在时要求 `prompt_tokens`、`completion_tokens`、`total_tokens` 是非负整数，保留这三项的值，不自行重新计算。其他 usage 明细暂不输出。
- 仅输出上述约定字段；上游新增的其他字段忽略，不将未知上游头或内部配置返回给客户端。必需结构缺失、类型错误或响应不是 JSON 时返回 502 `invalid_upstream_response`。

### 错误响应

当前端点的错误统一返回 JSON 对象，包含 `error.message`、`error.type`、`error.code`、`error.param`。message 使用简短的固定说明，不包含原始上游响应、异常堆栈或请求值；param 为输入字段路径或 null。

| 条件 | HTTP 状态 | `error.type` | `error.code` / `param` |
| --- | --- | --- | --- |
| 网关密钥缺失或无效 | 401 | `authentication_error` | `invalid_api_key` / null |
| JSON 无法解析、必需字段缺失、类型或值错误 | 400 | `invalid_request_error` | `invalid_request` / 可定位字段，否则 null |
| 不支持字段、角色、内容形式或 stream=true | 400 | `invalid_request_error` | `unsupported_parameter` / 对应字段路径 |
| 未知网关模型 | 404 | `invalid_request_error` | `model_not_found` / model |
| 非 JSON 请求 Content-Type | 415 | `invalid_request_error` | `unsupported_media_type` / null |
| 请求体超过配置上限 | 413 | `invalid_request_error` | `request_too_large` / null |
| 上游 400 或 422 | 400 | `invalid_request_error` | `upstream_rejected_request` / null |
| 上游 429 | 429 | `rate_limit_error` | `upstream_rate_limited` / null |
| 上游 401 或 403 | 502 | `api_error` | `upstream_authentication_error` / null |
| 其他上游非 200 状态、DNS 或连接失败 | 502 | `api_error` | `upstream_error` / null |
| 上游响应格式不符合成功契约 | 502 | `api_error` | `invalid_upstream_response` / null |
| 上游响应体超过配置上限 | 502 | `api_error` | `upstream_response_too_large` / null |
| 连接超时或请求总超时 | 504 | `api_error` | `upstream_timeout` / null |

以上映射是本项目的明确选择，不声明是所有供应商通用规则。上游 401 不解释为客户端网关密钥失效；非 200 状态优先按状态映射，超限响应体立即停止读取且不原样返回。上游重定向不跟随，所有路径均不自动重试。

### 超时、缓冲与日志

首条链路的初始配置默认值：连接超时 10 秒、上游调用总时限 120 秒、请求体上限 1 MiB、上游响应体上限 8 MiB。它们用于限制本机请求与缓冲，允许通过配置调整，不代表性能 SLA。配置必须为正值，连接超时不得大于总时限。

总时限从开始调用上游计时，包含连接、响应头和响应体读取；超时或体积超限时取消对应工作、关闭或归还连接，不能仅给客户端返回错误而让上游读取继续运行。连接释放不要求强制关闭可安全复用的连接。测试采用更小的时限和体积上限，不等待生产默认值。

记录请求标识、网关模型 ID、结果状态和耗时；不记录原始请求、完整消息、Authorization、上游密钥或原始上游错误体。上述日志要求同时覆盖校验、鉴权、上游错误与超时路径。

## 需求与验收映射

| 编号 | 来源 PRD | 行为 | 验收用例 |
| --- | --- | --- | --- |
| REQ-001 | PRD-006、PRD-007 | 配置完整时可本机启动，错误配置及时失败且不泄密 | TC-001、TC-002 |
| REQ-002 | PRD-008 | 网关鉴权独立于上游凭据，拒绝访问不调用上游 | TC-003、TC-004 |
| REQ-003 | PRD-001、PRD-008 | 按请求契约接受、拒绝及处理可选字段 | TC-005、TC-006、TC-007、TC-008、TC-009、TC-010 |
| REQ-004 | PRD-001、PRD-006 | 正确映射模型并传递有序历史；不透传客户端凭据 | TC-004、TC-011、TC-012 |
| REQ-005 | PRD-001 | 响应满足成功契约，不伪造结束原因或用量 | TC-011、TC-013、TC-014 |
| REQ-006 | PRD-008 | 按项目错误契约映射上游状态、异常及无效响应 | TC-015、TC-016、TC-017、TC-018 |
| REQ-007 | PRD-008 | 超时和体积有界，终止对应工作，不跟随重定向或自动重试 | TC-010、TC-018、TC-019、TC-020、TC-021 |
| REQ-008 | PRD-008 | 日志与错误信息不泄露请求和凭据 | TC-002、TC-022 |

## 验收用例

除启动和纯配置校验外，使用运行中的网关和可观测的本地模拟上游验证 HTTP 行为；断言实际请求、响应及调用次数，不只验证 mock 方法被调用。测试凭据均为固定假值。下表是待实现用例，尚无自动化测试通过记录。

| 编号 | 需求 | 前置条件、输入或上游行为 | 必须断言的结果 | 验证层级 |
| --- | --- | --- | --- | --- |
| TC-001 | REQ-001 | 完整测试配置，绑定 127.0.0.1 随机端口，模拟上游在线 | 应用启动；合法请求走通；关闭应用后无遗留任务 | HTTP 集成 |
| TC-002 | REQ-001、REQ-008 | 分别缺少必需项、空白值、非法地址、非正超时/上限或连接超时大于总时限 | 启动失败；指出配置项；不输出假密钥标记值 | 配置集成 |
| TC-003 | REQ-002 | 缺失、重复或错误 Authorization；同时使用无效 JSON 以检查先后顺序 | 401、invalid_api_key；上游调用 0 次 | HTTP 契约 |
| TC-004 | REQ-002、REQ-004 | 合法网关密钥，额外附带 Cookie 和测试自定义头 | 上游只收到配置的上游密钥及必要 HTTP 头；不含客户端密钥、Cookie 或自定义头 | HTTP 契约 |
| TC-005 | REQ-003 | 非法 JSON、根为数组、缺少 model/messages、空消息数组、缺少 content、数字字符串或浮点 max_tokens | 400、invalid_request；不隐式转换；上游调用 0 次 | 参数化 HTTP 契约 |
| TC-006 | REQ-003 | 合法范围边界及缺省/null 可选字段 | temperature 0/2、top_p 1、max_tokens 1/393216 可传；null 可选字段按契约省略，stream 归一为 false | 参数化 HTTP 契约 |
| TC-007 | REQ-003 | temperature -1/3、top_p 0/1.1、max_tokens 0/393217 | 400、invalid_request，param 指向对应字段；上游调用 0 次 | 参数化 HTTP 契约 |
| TC-008 | REQ-003 | stream=true、tools、未知字段、role=tool/developer、数组形式 content；未知字段值为 null | 400、unsupported_parameter；上游调用 0 次 | 参数化 HTTP 契约 |
| TC-009 | REQ-003 | 请求使用不存在的网关模型 ID | 404、model_not_found，param=model；上游调用 0 次 | HTTP 契约 |
| TC-010 | REQ-003、REQ-007 | 错误 Content-Type；另以测试上限 K 字节发送 K 和 K+1 字节合法 JSON（包含中文），覆盖有无 Content-Length | 前者 415；K 不因大小被拒绝，K+1 返回 413；按实际字节计数，拒绝时上游调用 0 次 | HTTP 契约 |
| TC-011 | REQ-004、REQ-005 | chat-default 映射 provider-model-a，上游固定返回合法 completion | 上游收到 provider-model-a、stream=false、thinking disabled；客户端收到 chat-default，其他约定字段保留；调用 1 次 | HTTP 契约 |
| TC-012 | REQ-004 | system/user/assistant/user 多轮历史，包含空字符串、中文和换行 | 消息角色、内容、顺序与输入一致；不额外插入消息或历史 | HTTP 契约 |
| TC-013 | REQ-005 | 上游分别返回 stop、length、content_filter；过滤场景 content=null | 三种结束原因原样输出，不把截断或过滤伪装成 stop | 参数化 HTTP 契约 |
| TC-014 | REQ-005 | usage 缺失、null 或合法三项计数；响应含额外未知字段 | 缺失/null 不补造计数；存在时保留值；不输出约定外字段 | 参数化 HTTP 契约 |
| TC-015 | REQ-006 | 上游依次返回 400/422、429、401/403、404/500/503 | HTTP 状态、type、code 按错误表；每次上游调用 1 次；无原始错误体 | 参数化 HTTP 契约 |
| TC-016 | REQ-006 | 上游 200 但返回非 JSON、缺少 id、choices 空/多项、错误 content/usage 类型、tool_calls 结束原因 | 502、invalid_upstream_response；不输出伪造 completion | 参数化 HTTP 契约 |
| TC-017 | REQ-006 | 上游地址连接被拒绝；DNS 失败用可控传输替身验证 | 502、upstream_error；无重试或泄露内部地址/堆栈 | HTTP 集成 / 传输层测试 |
| TC-018 | REQ-006、REQ-007 | 上游返回 302 且 Location 指向第二个模拟服务 | 502、upstream_error；原服务调用 1 次，目标服务调用 0 次 | HTTP 集成 |
| TC-019 | REQ-007 | 总时限设为 200 ms，上游迟迟不返回头；或持续慢速发送不结束的响应体 | 两种情况均在总时限触发后结束，返回 504；测试在 2 秒内观察完成与模拟上游连接终止，不依赖空闲超时 | HTTP 集成 |
| TC-020 | REQ-007 | 连接建立超过配置时限，使用可控传输或本地网络测试夹具 | 504、upstream_timeout；连接任务被取消；不使用外网不可达 IP 碰运气 | 传输层测试 |
| TC-021 | REQ-007 | 响应上限设为 K 字节；上游返回合法 K 字节响应及 K+1 字节响应，含未知长度的分块传输 | K 可成功；K+1 返回 502、upstream_response_too_large；读取终止，后续正常请求仍可成功 | HTTP 集成 |
| TC-022 | REQ-008 | 使用独特假密钥、消息及错误体标记，触发成功、鉴权、校验、上游失败与超时路径 | 日志含请求标识、状态、耗时；响应和日志不含秘密标记；错误不回显消息或原始上游正文 | 集成 / 日志捕获 |

TC-019 的 2 秒为测试环境的调度与观测容差，不是产品性能承诺。低层连接超时测试可使用受控替身，但不能替代总时限和响应体读取的实际 HTTP 测试。

真实 DeepSeek 冒烟在本地配置凭据后单独执行，限定模型、请求数量、输出长度和总时限，记录实际模型 ID 与结果；它不替代上述确定性测试，也不进入默认 CI。当前尚未执行。

## 待定问题与决定

| 事项 | 当前决定或待验证内容 | 影响 |
| --- | --- | --- |
| 网关鉴权 | 采用 PRD 建议的独立静态 Bearer Key；模型与上游凭据由服务端配置 | 方案需明确配置命名、测试注入与启动校验 |
| HTTP 与取消实现 | 沿用当前 MVC 工程作为起点；方案需证明总时限、响应体上限和取消可实际执行 | 在实现前选定传输与执行方式；不能仅设置 socket 读超时后宣称总时限已满足 |
| 测试设施 | 优先复用已有 JUnit；模拟上游须能观察请求、延迟、分块和断开 | 在方案中选择最小所需测试设施，确定测试类与命令 |
| 后续兼容性 | 当前字段白名单只覆盖参考链路；客户端可能附带其他字段 | 真实客户端验收前按证据扩展规格，不静默放宽或宣称完整兼容 |

## 协议依据与变更记录

资料查阅日期：2026-12-04。以下为协议依据，项目选择的字段子集、默认限额和错误映射以本文为准：

- [OpenAI Chat Completions](https://developers.openai.com/api/reference/resources/chat/subresources/completions/methods/create)：对外请求与响应的基本结构。
- [DeepSeek Chat Completions](https://api-docs.deepseek.com/api/create-chat-completion/)：上游字段范围、非思考模式与参数限制。

当前未复用 LiteLLM 源码，也未声明与其错误或字段处理完全一致；后续引用具体行为时再固定参考 commit 并记录差异。关键样例与预期在实现测试时固化到仓库，不能依赖浮动文档作为唯一回归依据。

| 日期 | 变化与原因 | 影响 |
| --- | --- | --- |
| 2026-12-04 | 根据已确认 PRD 建立首条非流式链路规格与验收用例 | REQ-001 至 REQ-008、TC-001 至 TC-022；尚未实现 |

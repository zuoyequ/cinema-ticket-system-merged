# 影院购票与影视周边商城

前端为原生微信小程序，后端为 Java 17 / Spring Boot 3.2.2 / MyBatis。

## 已接入的技术与业务用途

| 技术 | 真实调用位置 | 用途 |
| --- | --- | --- |
| MySQL | 原有业务表、新增事件箱和通知表 | 保存订单、影片、用户与通知 |
| Redis | `BuyTicketService` / `CacheService` | 影片列表缓存 |
| Memcached | `ShoppingService` / `ProductCacheService` | 商品列表缓存，10 分钟 TTL；新增商品后失效 |
| ZooKeeper / Curator | `SeatLockService` | 选座分布式锁 |
| Kafka | `OrderEventService` → `OrderOutboxPublisher` → `OrderNotificationConsumer` | 商城订单异步通知 |
| RabbitMQ | `TicketRabbitPublisher` → `TicketRabbitConsumer` | 影票预订提醒，支持经事件箱补发 |
| Spring Security | `TicketSecurityConfig` / `TicketAccessTokens` | 校验登录令牌，限制影票订单及提醒访问 |
| SLF4J / Logback | 影票登录、预订和通知 / `logback-spring.xml` | 按日志级别输出，用订单号追踪流程 |
| Kubernetes | `kustomization.yaml` / `k8s/workloads.yaml` | 部署六个服务，后端双副本、健康检查、持久化数据库和 Kafka |

### 影票订单

选场次、选座后点击“确认购票”，确认演示预订，后端会在同一事务中保存 `ticket_order` 和 `ticket_order_seat`。没有接入真实支付，因此状态为“已预订”，不显示为已付款。成功后可直接跳转“我的订单 → 影票订单”。

影票按用户 ID 和角色查询；每个场次的同一座位只能生成一份预订。一次最多五座，失败时整单回滚；同一请求重试返回原订单。ZooKeeper 场次锁配合 MySQL 场次行锁、唯一约束，在双副本和 ZooKeeper 不可用时也防止重复占座。

新增表由后端启动时的 `backend/src/main/resources/db/middleware.sql` 自动创建，不删除已有数据。旧版本只有座位状态、没有保存用户和场次的购票记录，无法可靠还原历史影票订单；原来已经标为不可选的座位会保留。

- `GET /ticket_show?id=1`：场次详情。
- `GET /ticket_seats?showId=1`：当前场次座位及可选状态。
- `POST /check_login`：表单字段 `telephone`、`password`、`type`，登录成功返回 `accessToken`。
- `POST /ticket_orders`：带 Authorization Bearer 令牌，JSON 字段为 `showId`、`seatIds`、`requestId`。
- `GET /ticket_orders` 和 `GET /ticket_notifications`：带同样的令牌，查询当前账号的影票订单与提醒。

`seatings` 原始演示数据只提供一份座位布局，所有场次复用该布局；新增预订通过“场次 + 座位”区分库存。Kafka 的异步通知链路仍用于商城商品订单。

### Kafka 业务流程

1. 原有 `/insert_shoppingorder` 接口在一个 MySQL 事务内保存订单及 `order_event_outbox` 事件，返回值仍是影响行数。
2. 后台每 2 秒查询待发送事件，向 `cinema.order-created` 主题发布 JSON，收到 broker 确认后标记已发送。
3. 消费者将通知保存到 `order_notification`，微信小程序“我的订单”页面展示通知并每 5 秒刷新。
4. Kafka 故障不阻止订单提交；待发送事件留在数据库，恢复后自动补发。
5. 使用至少一次投递语义。消费者以 `event_id` 主键去重，防止重复消息生成重复通知；不是跨 MySQL/Kafka 的全局 exactly-once 事务。
6. 多个后端副本使用 `FOR UPDATE SKIP LOCKED` 分配待发送事件，并共享同一消费组。

通知是站内订单创建提醒，不调用短信、微信订阅通知或支付平台。历史演示订单没有事件，不会自动补发通知。

### Memcached 业务流程

商品列表先读 Memcached，未命中再查 MySQL 并写缓存。JSON 反序列化后恢复为 `List<Shopping>`。缓存连接异常、超时或内容损坏时返回数据库结果。新增商品调用缓存删除；若删除时缓存故障，旧缓存最多保留到 10 分钟 TTL。

## 用 Docker Compose 运行（本机现有方式）

先启动 Docker Desktop。在项目根目录 PowerShell 执行：

```powershell
# 网络需要本机代理时设置，端口以自己的代理软件为准。
$env:HTTP_PROXY="http://127.0.0.1:7890"
$env:HTTPS_PROXY="http://127.0.0.1:7890"
docker compose up -d --build
docker compose ps
docker compose logs -f backend
```

Compose 启动 Nginx、后端、MySQL、Redis、ZooKeeper、Kafka、Memcached、RabbitMQ、Nacos、Prometheus 和 Grafana。Elasticsearch 通过 `search` profile 按需启动。Kafka 使用独立 KRaft 模式，客户端通过容器网络访问 `kafka:9092`。

首次使用全新 MySQL 数据卷时导入 `sql/init.sql`。后端每次启动仅执行 `CREATE TABLE IF NOT EXISTS` 新增事件箱和通知表，不重置已有数据。不要对已有数据重新执行 `sql/init.sql`，它包含删表语句。

- Nginx 网关：`http://127.0.0.1:8080`
- 健康检查：`http://127.0.0.1:8080/actuator/health`
- 商品接口：`http://127.0.0.1:8080/get_shopping`
- 通知接口：`http://127.0.0.1:8080/order_notifications?id=2`
- MySQL：`127.0.0.1:3307`，库 `cinema`，演示账号 `root / 123456`
- Memcached：`127.0.0.1:11211`，仅绑定本机；它是易失缓存，不需要数据卷。

### Nginx、Hybrid 与 ECharts

在项目根目录运行 `docker compose up -d --build`。Compose 将本机 `8080` 交给 Nginx，Nginx 通过服务名 `backend:8080` 转发 API，并直接提供 `web/h5` 的网页和资源。用 Compose 演示时，在 `frontend/utils/api.js` 将 `const API_BASE_URL` 设为 `CINEMA_GATEWAY_URL`，然后在微信开发者工具重新编译。可以用下列命令检查。

```powershell
docker compose config --services
docker compose ps nginx backend
docker compose exec nginx nginx -t
curl.exe --noproxy "*" -i http://127.0.0.1:8080/get_moviecontent3
curl.exe --noproxy "*" -i http://127.0.0.1:8080/api/cinema/films
curl.exe --noproxy "*" -i "http://127.0.0.1:8080/api/cinema/screenings?index=1"
curl.exe --noproxy "*" -I http://127.0.0.1:8080/h5/
docker compose logs --tail 20 nginx
```

`X-Cinema-Route` 区分影片接口 `catalogue`、排片接口 `screenings` 和网页/海报 `static`。响应里的 `X-Request-Id` 可以在 Nginx 访问日志中定位同一条请求。日志记录上游状态和耗时，省略查询参数。原有的接口地址仍可访问。

在微信开发者工具里登录管理员，打开「我的 → 影院场刊」。原生页使用 `wx.request` 读取现有数据库中的影片评分和排片，由 `ec-canvas` 和 ECharts 在同一张图上切换两个指标。点击柱子会选中对应影片，下面显示场次并可打开原生选座页。排片日期随数据库内容显示。

点击「打开 H5 影院场刊」，原生页把选中的影片 ID 传给 `web-view`。WebView 显示的场刊会直接展开同一部影片的简介和排片。场刊内可按片名或类型搜索，也可按评分或片名排序。影片数据和排片通过同一个 Nginx 入口加载，海报复用项目内的素材。ECharts 随小程序一起编译。

开发者工具的编译模式也提供「影院场刊 · 原生图表」和「影院场刊 · WebView」，可直接打开对应画面录屏。使用 Docker 启动前，先确认宿主机的相关端口空闲，尤其是 Nginx 要使用的 `8080`。

本地 `127.0.0.1` 用于电脑调试。真机或发布环境需要可访问的 HTTPS 业务域名，并配置小程序的合法请求域名和 `web-view` 业务域名。默认的 Kubernetes NodePort 地址为 `30080`，原生图表可直接读取现有 API。WebView 使用单独的 `CINEMA_GATEWAY_URL`，对应的网关必须提供 `/h5/`，并连接同一部署环境的后端。

### 微信小程序

用 Compose 演示时，把 `frontend/utils/api.js` 的 `API_BASE_URL` 设为 `CINEMA_GATEWAY_URL`（默认 `http://127.0.0.1:8080`）。微信开发者工具导入 `frontend`，使用有效的小程序 AppID 或工具提供的测试号，启用本地设置“不校验合法域名”，点击编译。使用电脑模拟器；真机不能通过手机自身的 `127.0.0.1` 访问电脑。

| 角色 | 手机号 | 密码 |
| --- | --- | --- |
| 普通游客 | 12454657781 | 123456 |
| 会员 | 15465484547 | 123456 |
| 管理员 | 15454785658 | 123456 |

商品下单后，在“我的订单”查看订单通知。影片仍使用 Redis，商城商品使用 Memcached。

## 影票预订的部署与录屏讲解

### 1. 启动 Compose 服务

打开 Docker Desktop，在项目根目录运行以下命令。第一条构建 Java 后端并在后台启动服务，第二条检查状态。

    docker compose up --detach --build
    docker compose ps

如果电脑已有其他项目占用 Redis 的 6379 端口，在同一个 PowerShell 窗口使用这份本地覆盖配置。Java 后端仍通过 Compose 的内部网络访问影院自己的 redis:6379。

    $redisOverride = Join-Path $env:TEMP 'cinema-redis-local.yml'
    @'
    services:
      redis:
        ports: !reset []
    '@ | Set-Content -LiteralPath $redisOverride -Encoding ASCII
    docker compose -f docker-compose.yml -f $redisOverride up --detach --build
    docker compose ps

| 容器 | 录屏时讲什么 |
| --- | --- |
| mysql | 保存账号、订单、座位、令牌摘要、事件箱和通知。首次创建数据卷时导入演示数据。 |
| redis | 缓存影片列表。内部端口 6379，发生主机端口冲突时可取消外部映射。 |
| zookeeper | 为选座提供场次锁。 |
| memcached | 缓存商城商品列表。 |
| kafka | 保留原商城订单的异步通知。 |
| rabbitmq | 影票提醒的消息服务器，后端连接 rabbitmq:5672。数据卷保留队列数据，容器自带健康检查。 |
| backend | Dockerfile 先用 Maven 打包，再用 Java 17 JRE 运行 jar。容器内通过 `backend:8080` 提供接口。 |
| nginx | 对本机发布 8080 端口，把小程序请求转发到 `backend:8080`。 |
| nacos、prometheus、grafana | 分别提供配置与发现、指标采集和可视化，详细配置见「服务治理与监控」。 |
| elasticsearch | 可选的电影搜索服务，详细配置见「Elasticsearch 电影搜索」。 |

打开 <http://127.0.0.1:8080/actuator/health> 看 UP。RabbitMQ 控制台是 <http://127.0.0.1:15673>，本机演示用户名为 cinema，密码默认 cinema-local-demo，可在首次创建数据卷前通过 TICKET_RABBIT_PASSWORD 设置。管理端口选 15673，避免与常用的 15672 冲突。后端允许在 RabbitMQ 暂不可用时先处理购票。

录屏时打开 `docker-compose.yml`。先看 `image`，说明中间件用各自的镜像。再看 `backend.build`，说明只有 Java 后端需要从源码构建。用 RabbitMQ 举例，指出环境变量设置账号、`ports` 发布管理页面、`volumes` 保存消息数据、`healthcheck` 检查服务是否启动。最后打开 `backend/Dockerfile`，说明 Maven 阶段生成 JAR，Java 17 阶段用 `java -jar` 启动。用 `docker compose ps` 把配置和实际运行的容器对应起来。

### 2. 登录与权限

口播可以这样讲：“要保护的是购票和影票订单。小程序用 POST 提交账号信息，后端返回有效期八小时的随机令牌。数据库存的是令牌的 SHA-256 摘要。接着，小程序在 Authorization 请求头里带令牌。Spring Security 的过滤器找到当前账号后，订单接口直接用这个账号查订单。没有令牌返回 401，携带有效令牌但指定另一个账号时返回 403。”

打开 TicketSecurityConfig.java，展示 securityMatcher 和 TicketBearerFilter。切到 TicketOrderController.java，展示 AuthenticationPrincipal 和 verifyOwner。最后打开 TicketAccessTokens.java，指出令牌的失效时间和数据库存储方式。权限改造覆盖影票接口，账号表仍沿用课程演示数据。对外部署还需要 HTTPS、密码哈希与登录限流等配套措施。

### 3. RabbitMQ 和断线补发

口播可以这样讲：“影票预订必须先保存。TicketOrderService 把订单、座位和待发送的订单号写进同一个数据库事务。后台每两秒检查未发送事件，把订单号发到 cinema.ticket 交换机，用 ticket.booked 路由到影票提醒队列。RabbitMQ 确认且消息可路由后，发送器才填写 sent_at。消费者写入通知时用订单号作主键，所以收到同一订单多次也只保留一条提醒。”

依次打开 TicketOrderService.java、TicketRabbitConfig.java、TicketRabbitPublisher.java、TicketRabbitConsumer.java。RabbitMQ 控制台的 Exchanges 和 Queues 页面能看到普通队列与失败消息队列。发送失败会留在 MySQL 事件箱重试。消费连续失败三次后进入失败队列，供排查。消息传递采用至少一次语义。

在小程序登录、选座预订，打开“我的订单 → 影票订单”查看提醒。也可在终端重复以下验收。每次会预订一个本地演示座位，并保留该笔订单供回看。故障模式先停止本项目的 RabbitMQ，验证订单仍可保存、提醒暂未生成，再启动 RabbitMQ 并等待补发。

    powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\ticket-stack-smoke.ps1
    powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\ticket-stack-smoke.ps1 -TestOutage

### 4. 日志和验证

口播可以这样讲：“代码用 SLF4J 写日志，Logback 决定格式和级别。令牌或密码不写入这条业务日志。用同一个订单号过滤，就能看到预订、发送确认和通知落库。遇到 RabbitMQ 故障，还能看到待发送事件留在数据库事件箱。”

    docker compose logs backend | Select-String 'ticket_booking_succeeded|ticket_message_pending|ticket_message_published|ticket_notification_saved'
    docker compose exec rabbitmq rabbitmqctl list_queues name messages consumers
    mvn -f backend/pom.xml test

Logback 控制台格式在 `application.properties` 的 `logging.pattern.console` 中配置。数据库 SQL 迁移在 `backend/src/main/resources/db/middleware.sql`，应用启动时创建新增表。本段演示使用本机 Compose，保留挂载卷才能继续查看已有订单和通知。

答辩时可以用三个观察结果收尾。无令牌返回 401，越权查单返回 403，说明账号身份和订单归属都有检查。暂停 RabbitMQ 后能继续预订，恢复后提醒补发一次，说明消息服务故障与购票请求已隔离。按同一个订单号筛选出预订、待发送、发送确认和提醒落库，说明故障前后可追踪。这些实验验证业务行为，没有测量延迟或吞吐量提升。

## 验证 Kafka 与 Memcached

新增测试覆盖影票多座位事务、同座并发、请求重试与用户隔离，以及商城订单/事件原子提交、事务回滚、发送失败重试、重复消息去重、缓存反序列化和缓存故障回退：

```powershell
docker build --target tests -t cinema-backend-tests ./backend
```

运行真实服务的端到端验证：

```powershell
./scripts/verify-middleware.ps1
# 额外短暂停止并恢复 Kafka、Memcached，验证事件补发与数据库回退。
./scripts/verify-middleware.ps1 -FaultRecovery
# 验证 Kubernetes 中独立运行的商品缓存与 Kafka 订单通知链路。
./scripts/verify-middleware.ps1 -Kubernetes
```

脚本只创建一笔没有支付操作的本地测试订单，按该订单 ID 清理新增测试记录，不删除已有业务数据。故障恢复模式会短暂停止服务，应在没有其他人在操作演示系统时执行。正常退出后 Kafka、Memcached 会恢复运行。

观察实际处理日志：

```powershell
docker compose logs backend | Select-String 'Memcached|Kafka|订单事件'
docker compose exec kafka /opt/kafka/bin/kafka-topics.sh --bootstrap-server kafka:9092 --describe --topic cinema.order-created
```

## 用 Kubernetes 部署

这套配置面向本机 Docker Desktop 的单节点课程演示，不是生产高可用方案。数据库、Kafka 均为单副本；后端为双副本。

1. Docker Desktop 设置中启用 Kubernetes，选择 **kubeadm / 单节点**，等待集群 Ready。此脚本复用 Docker 本地镜像，不适用于远程集群或尚未导入镜像的 kind 集群。
2. 使用同一根目录运行：

```powershell
./scripts/deploy-kubernetes.ps1
# 镜像已经构建过时可加 -SkipBuild
```

脚本显式使用 `docker-desktop` 上下文，只部署到 `cinema` 命名空间。Kustomize 自动生成应用 ConfigMap、数据库初始化 ConfigMap 和演示 Secret。每次部署后端使用新的本地镜像标签，以便滚动更新。

Kubernetes 使用自己的 PVC，与 Compose 的数据库、Kafka 数据卷相互独立。首次部署使用演示数据，不自动迁移当前 Compose 中新增的业务记录。PVC 在正常更新工作负载时保留。Docker 的数据虚拟磁盘已设置在 F 盘，容器和集群数据由 Docker Desktop 管理。

部署后验证：

```powershell
kubectl --context docker-desktop -n cinema get pods,services,pvc
kubectl --context docker-desktop -n cinema logs deployment/backend --all-pods=true
# 浏览器打开 http://localhost:30080/get_moviecontent3
```

小程序默认使用 Kubernetes 的 30080 端口。若本地开发配置使用 8080，也可以用端口转发访问 Kubernetes 后端：

```powershell
# 停止 Compose 服务以释放端口和内存，保留已有数据卷。
docker compose stop
kubectl --context docker-desktop -n cinema port-forward service/backend 8080:8080
```

保持端口转发窗口打开，再编译小程序。退出端口转发按 Ctrl+C。回到 Compose 可执行 `docker compose up -d`。

扩缩容演示：

```powershell
kubectl --context docker-desktop -n cinema scale deployment/backend --replicas=3
kubectl --context docker-desktop -n cinema get pods
kubectl --context docker-desktop -n cinema scale deployment/backend --replicas=2
```

Kubernetes 的就绪/存活探针使用 Actuator。MySQL、Kafka 使用 PVC；Redis 和 Memcached 仅存缓存，重建后按需回填。后台事件发布使用数据库行锁，消费者共享 Kafka 消费组，支持后端副本共同运行。

## 本地 IDE 配置

JDK 17 + Maven，初始化 MySQL 后运行 `FuwuwaibaoApplication`。默认 `KAFKA_ENABLED=false`、`MEMCACHED_ENABLED=false`，方便只用数据库调试；事件仍保存在事件箱中，但不会被消费。启用真实中间件时设置对应环境变量。

| 环境变量 | 示例 |
| --- | --- |
| DB_URL | jdbc:mysql://localhost:3307/cinema?serverTimezone=GMT%2B8 |
| DB_USERNAME / DB_PASSWORD | root / 123456 |
| REDIS_HOST / REDIS_PORT | localhost / 6379 |
| ZK_CONNECT | localhost:2181 |
| MEMCACHED_ENABLED / MEMCACHED_SERVERS | true / localhost:11211 |
| KAFKA_ENABLED / KAFKA_BOOTSTRAP_SERVERS | true / 可从宿主机访问的 broker 地址 |

Compose 中 Kafka 只公布容器内地址。本地 IDE 若要连接它，需要另配对外 listener；直接用 Compose 运行完整后端最方便。

购票订单和提醒接口已启用 Bearer 令牌校验。以上 Kubernetes 配置继续使用演示凭据，购票提醒的 RabbitMQ 部署步骤以 Docker Compose 小节为准。请在本地实验环境使用这些演示配置。

## 参考资料

- [Apache Kafka Docker](https://kafka.apache.org/39/getting-started/docker/)
- [XMemcached 客户端](https://github.com/killme2008/xmemcached)
- [Docker Desktop Kubernetes](https://docs.docker.com/desktop/use-desktop/kubernetes/)

## 服务治理与监控

新增 Nacos 注册/配置中心、Sentinel 接口限流、Prometheus 和 Grafana。
默认选座上限 120 QPS、预订上限 20 QPS。限流返回 HTTP 429 和 message；
无效请求、座位冲突等仍保留原来的 HTTP 400/409，不会被统一兜底吞掉。
本次配置提供限流，没有配置熔断规则。

在根目录运行 `docker compose up -d --build`。首次启动会下载镜像和 Maven 依赖。

| 服务 | 入口 | 说明 |
| --- | --- | --- |
| 后端 | http://127.0.0.1:8080/actuator/health | 健康检查 |
| Nacos | http://127.0.0.1:8848/nacos/ | 本地演示配置中心，未开启鉴权 |
| Prometheus | http://127.0.0.1:9090 | 指标采集 |
| Grafana | http://127.0.0.1:3000 | 初始演示账号 admin / admin |

在 Nacos 中新建配置，Data ID 为 `fuwuwaibao.properties`，Group 为 `DEFAULT_GROUP`：

```properties
cinema.sentinel.ticket-order-flow-qps=20
cinema.sentinel.ticket-seat-flow-qps=120
```

发布后动态刷新；恢复为上面的数值即可恢复默认阈值。应用只使用这一套属性生成限流规则，
不再同时订阅另一套 JSON 规则。Sentinel 控制台没有随 Compose 部署，也不是运行必需服务。
如另外部署控制台，可给后端设置 `SENTINEL_DASHBOARD=控制台主机:端口`。

小程序使用电脑模拟器连接 8080 端口。使用微信开发者工具导入 `frontend`，
设置你自己的有效 AppID 或工具支持的测试号，开启“不校验合法域名”。
没有把组员的个人测试 AppID 覆盖到共享配置。

运行后端现有业务测试及新增限流回归测试（使用 H2，无需外部数据库）：

```powershell
cd backend
mvn test
```

默认的 `FuwuwaibaoApplicationTests` 是完整应用上下文测试，需要先配置 MySQL 等运行环境，未计入上述独立回归测试。

数据库初始化只在空数据卷首次运行时执行。不要用 `docker compose down -v` 或重导
`sql/init.sql` 来处理代码合并，这会删除或重置数据库数据。


## Elasticsearch 电影搜索（可选）

搜索电影名称、主演和英文名。返回原有 MovieContentInfo 字段，保留电影 ID 和海报。
使用 Elasticsearch HTTP API、内置 cjk 中文分析器，无需新增 Maven 依赖或分词插件。

Elasticsearch 使用独立 `search` profile；原有启动命令、电影列表、登录、购票、商城和订单
不依赖它。ES 不可用或尚未导入时，搜索返回 HTTP 503，首页保留原列表，清空关键词恢复浏览。
普通用户、会员和管理员首页均支持输入关键词后按键盘“搜索”或点击放大镜。

在项目根目录 PowerShell 执行：

```powershell
# 新增服务单独启动，不重启数据库等原有服务。
docker compose --profile search up -d elasticsearch
# 等待该服务健康，再更新后端。后端更新会有短暂重启。
docker compose --profile search ps elasticsearch
docker compose up -d --build --no-deps backend
# 后端健康检查为 UP 后，手动同步电影数据。
Invoke-RestMethod -Method Post -Uri 'http://127.0.0.1:8080/api/search/movies/sync'
$keyword = [uri]::EscapeDataString('孤注')
Invoke-RestMethod -Uri "http://127.0.0.1:8080/api/search/movies?keyword=$keyword"
```

- `GET /api/search/movies?keyword=孤注&size=20`：默认最多 20 条，上限 50 条；空词查询全部（受 size 限制）。
- `POST /api/search/movies/sync`：从 MySQL 直接读取完整电影数据，手动更新搜索快照，不修改 MySQL。
- 新增、修改或删除电影后需重新同步；没有实时同步任务。同步完成前，新电影仍可通过原列表浏览。
- 先写入新的版本索引，全部成功后原子切换 `cinema_movies` 别名。写入失败保留旧索引和别名。
- 为避免超时结果不确定时误删数据，本示例保留历史索引。大量重复同步会占用空间，可在维护时
  查看 `GET http://127.0.0.1:9200/_cat/indices/cinema_movies_*?v` 并只清理未被别名使用的旧版本。
- cjk 提供基础中文分词搜索，不支持拼音及任意子串匹配。同步接口用于本机演示维护；公开部署前需保护该接口。
- 端口 9200 仅绑定本机，数据放在独立 `cinema-es-data` 数据卷。不要删除现有数据库数据卷。

验证：

```powershell
node --test scripts/movie-search.test.cjs
# 后端可用 Maven 运行以下独立回归测试；无需启动 ES。
# 在 backend 目录执行：
mvn "-Dtest=TicketOrderTest,OrderMessagingTest,ProductCacheTest,TicketGovernanceTest,MovieSearchTest" test
```


## 热映演示电影与新增测试

`backend/src/main/resources/db/demo-hot-movies.sql` 是可重复执行的手动演示数据脚本，
新增“星海远航（演示）”“城市追光（演示）”“夏日回声（演示）”，状态均为 `choice=2`。
片名、演员、评分及上映日期均为虚构测试数据，海报复用项目现有本地图片。
每部配两个 11月29日 的演示场次。主键由数据库自动生成，不覆盖已有影片或场次；
脚本不在自动初始化列表中，不会在每次启动时写入数据库。

测试文件位于 `backend/src/test/java/com/fuwuwaibao`：

- `HotMovieDataTest`：6 项测试，验证热映状态及字段、场次关联、重复导入、保留原有数据、
  原列表/详情、会员购票与重试、同座冲突。
- `MovieSearchControllerTest`：4 项测试，验证中文搜索字段、无结果、默认参数、同步接口方法及数量。

测试使用独立内存数据库或 MockMvc，不向真实 MySQL 生成订单，不要求启动 Elasticsearch。
在 backend 目录执行：

```powershell
mvn "-Dtest=HotMovieDataTest,MovieSearchControllerTest" test
# 包含原有及搜索回归测试：
mvn "-Dtest=TicketOrderTest,OrderMessagingTest,ProductCacheTest,TicketGovernanceTest,MovieSearchTest,HotMovieDataTest,MovieSearchControllerTest" test
```

手动更新数据库后，需要清除 Redis 的 `cinema:movie:list` 缓存，并调用
`POST /api/search/movies/sync` 更新搜索索引；已打开的小程序页面重新编译/刷新即可读取新列表。


## 完整版 Kubernetes 启动

已补齐 Elasticsearch、Nacos、Prometheus、Grafana。后端保持双副本，Prometheus 按 Pod 分别采集指标。
使用本机 Docker Desktop kubeadm 集群，在项目根目录 PowerShell 执行：

```powershell
.\scripts\start-kubernetes.ps1 -StopCompose -SeedDemoMovies
# 镜像已构建且源码没有变化时，可追加 -SkipBuild。
```

脚本先构建镜像，再停止 Compose 容器（保留数据卷）、更新 Kubernetes、等待服务就绪、
备份 Kubernetes 数据库并按需添加三部演示影片、同步搜索索引，小程序直接连接 Kubernetes 的 NodePort 30080。
失败时会尝试恢复 Compose 环境。小程序连接 127.0.0.1:30080；导入 frontend 后重新编译。

Kubernetes 与 Compose 使用独立数据卷。三部演示影片可重复导入，其他 Compose 订单和账号修改
不会自动复制到 Kubernetes，也不会覆盖已有 Kubernetes 数据。小程序不依赖 kubectl port-forward 进程。

- 后端 NodePort：http://127.0.0.1:30080
- Nacos：http://127.0.0.1:30088/nacos/
- Prometheus：http://127.0.0.1:30090
- Grafana：http://127.0.0.1:30300（初始演示账号 admin/admin）
- Elasticsearch 为集群内部服务，数据保存在独立 PVC。

查看状态：`kubectl --context docker-desktop -n cinema get pods,services,pvc`。
本配置用于本机课程演示；中间件仍为单副本，不是生产高可用部署。


## 小程序接口地址

所有小程序请求统一读取 `frontend/utils/api.js` 的 `API_BASE_URL`。
当前运行模式为 Kubernetes，地址是 `http://127.0.0.1:30080`，直接访问 Service NodePort，
避免 Pod 重启后 kubectl port-forward 退出导致登录连接失败。
如果切回 Compose，将 `const API_BASE_URL` 设为 `CINEMA_GATEWAY_URL`（默认 `http://127.0.0.1:8080`），然后在开发者工具重新编译。
这一设置仅适用于电脑模拟器；真机需要电脑可访问的局域网地址。

地址和登录回归测试：`node --test scripts/backend-routing.test.cjs scripts/movie-search.test.cjs`。

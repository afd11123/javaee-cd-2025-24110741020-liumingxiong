# 班级学生成绩管理系统

> 题目：班级学生成绩管理系统
> 学号：24110741020　姓名：刘明雄　班级：2024 级软件工程
> 课程：Java EE 及高级开发课程设计　指导教师：徐冰

## 一、项目简介

一个给单个班级用的成绩管理小系统。教师登录后可以录入、修改、删除成绩，并按科目查看人数、及格数、平均分和及格率；学生登录后只能看到自己的成绩和个人统计。

不用 Spring，不用 MyBatis，就是原生 Servlet + JSP + JDBC，目的是把 Java EE 的请求处理链路（过滤器 → Servlet → 业务 → DAO → 视图）走一遍，把每一层在干什么弄清楚。

**已实现的功能**

| 功能 | 角色 | 说明 |
| --- | --- | --- |
| 登录 / 退出 | 全部 | 账号密码校验，按角色跳转，30 分钟会话超时 |
| 全班成绩列表 | 教师 | 明细表 + 四个汇总卡片 + 按科目统计表 |
| 新增 / 修改成绩 | 教师 | 八个字段校验规则，一次列出全部错误，失败回填表单 |
| 删除成绩 | 教师 | 二次确认，删除后统计同步 |
| 本人成绩 | 学生 | 只读自己的，含平均分与及格率 |
| 权限控制 | — | 过滤器统一拦截 + Servlet 内二次判断 |

**有意没做的**：Excel 批量导入、排名与绩点、科目字典表、修改密码、软删除。原因写在 `docs/需求/需求规格说明书.md` 的 2.3 节。

## 二、技术栈

- JDK 8
- Maven 3.9
- Servlet 4.0 / JSP 2.3 / JSTL（javax.*，Java EE 8）
- MySQL 8.0.16+（CHECK 约束需要此版本才真正生效）
- Tomcat 9
- 前端原生 HTML/CSS，无框架

代码规模：14 个 Java 类、1947 行有效代码、108 个方法（平均每方法 18 行）；4 个 JSP；CSS 454 行；2 张表。

## 三、快速开始

### 1. 建库

```bash
mysql -u root -p < db/score_management.sql
```

脚本会创建 `score_management` 库、`user` 和 `score` 两张表，并插入 4 个账号和 9 条演示成绩。

### 2. 配置数据库连接

```bash
copy src\main\resources\db.properties.example src\main\resources\db.properties
```

然后编辑 `db.properties`，把 `jdbc.password` 改成你自己的 MySQL 密码。

这个文件被 `.gitignore` 排除，不会进仓库。

### 3. 打包

```bash
mvn clean package
```

产物在 `target/score-management.war`。

### 4. 部署

把 war 复制到 Tomcat 的 `webapps` 目录，启动 Tomcat，访问：

```
http://localhost:8080/score-management/
```

更详细的步骤（含 JDK、Tomcat 环境配置、常见报错）见 `docs/设计/部署说明.md`。

### 5. 演示账号

| 账号 | 密码 | 角色 | 姓名 |
| --- | --- | --- | --- |
| teacher | 123456 | 教师 | 张老师 |
| 20230001 | 123456 | 学生 | 李小明 |
| 20230002 | 123456 | 学生 | 王小华 |
| 20230003 | 123456 | 学生 | 赵小雨 |

部署完成后建议先访问 `/score-management/health`，页面会告诉你数据库是否连通。这比直接登录然后猜哪里出错快得多。

## 四、目录结构

```
.
├── README.md                     本文件
├── AI_LOG.md                     AI 协作记录
├── pom.xml                       Maven 构建配置
├── db/
│   └── score_management.sql      建库建表 + 演示数据
├── docs/
│   ├── 需求/
│   │   └── 需求规格说明书.md      功能需求、异常流程、验收清单
│   ├── 设计/
│   │   ├── 架构设计说明书.md      分层结构、7 条关键设计决策（ADR）
│   │   ├── 数据库设计说明书.md    表结构、索引、约束、常用 SQL
│   │   ├── 接口清单.md           9 个接口的参数与响应契约
│   │   └── 部署说明.md           环境配置与部署步骤
│   ├── 测试/
│   │   └── 测试用例与报告.md      64 条用例、执行方法、缺陷跟踪
│   └── 工程总结报告.md            做了什么、踩了什么坑、AI 怎么用
└── src/
    ├── main/java/com/score/
    │   ├── entity/               User、Score、SubjectStat
    │   ├── dao/                  UserDao、ScoreDao
    │   ├── service/              ScoreService（校验与统计）
    │   ├── servlet/              Login、Logout、TeacherScore、StudentScore、Status
    │   ├── filter/               EncodingFilter、AuthFilter
    │   └── util/                 DBUtil
    └── main/webapp/
        ├── login.jsp             登录页
        ├── teacherIndex.jsp      教师端（列表 + 表单）
        ├── studentIndex.jsp      学生端
        ├── error.jsp             统一错误页
        ├── css/style.css         手写样式
        └── WEB-INF/web.xml       路由、过滤器、会话、错误页配置
```

## 五、几个设计要点

写在这里，方便快速理解代码为什么这么写。完整推导见 `docs/设计/架构设计说明书.md`。

1. **写操作全部用 POST + 重定向（PRG）**。新增成功后 302 回列表页，用户按 F5 不会重复插入。
2. **权限校验两道**。`AuthFilter` 拦一次，Servlet 内 `requireTeacher` 再判一次。冗余是故意的，防止过滤器配置被改坏。
3. **校验集中在 `ScoreService`，一次收集全部错误**。不是遇到第一个错误就返回，用户填五个字段只错一个不该全部重填。
4. **数据库约束是最后一道防线**。分数范围、角色取值、重复录入都在表结构里定死，Java 的校验只负责给出人话提示。
5. **学生端只认 Session 里的 id**，不接受前端传入的学生编号，改 URL 也看不到别人的成绩。

## 六、已知问题

这些是明确的、已在文档中登记的缺陷，不是遗漏：

| 问题 | 影响 | 改进方向 |
| --- | --- | --- |
| 密码明文存储 | 库泄露即账号全丢 | 改 BCrypt |
| 无数据库连接池 | 并发高时连接耗尽 | 引入 HikariCP |
| 统计在内存计算 | 数据量大时变慢 | 改 SQL 的 GROUP BY |
| 无分页 | 数据多时列表页卡 | 加 LIMIT |
| 无单元测试 | 改代码靠手点验证 | 引入 JUnit |
| 无 CSRF 防护、无登录失败限制 | 存在攻击面 | 加 token 与失败计数 |

详细分析见架构设计说明书第七、八节，以及需求规格说明书 4.4 节。

## 七、AI 工具使用声明

本项目在开发过程中使用了 AI 编程助手（工具：DeepSeek）。

- **使用范围**：生成初始代码骨架、查询语法、解释报错、生成初版 CSS
- **本人负责**：需求与表结构设计、逐行读懂代码、修正 AI 的错误（如及格率整数除法）、补充校验逻辑、环境调试、部署与数据核对
- **实质性协作**逐条记录在 `AI_LOG.md`，包含提示要点、AI 产出、本人的修改与取舍
- 所有 AI 生成内容均经逐行核对，核心业务代码本人能解释每一行的作用

需要说明的是：`StatusServlet` 中读取 Servlet 容器版本信息的那一段，只掌握了用法、未完全理解其底层 API，已在工程总结报告 5.4 节如实记录。
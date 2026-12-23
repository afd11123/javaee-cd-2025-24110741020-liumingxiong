package com.score.servlet;

import com.score.util.DBUtil;

import javax.servlet.ServletException;
import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.PrintWriter;
import java.sql.Connection;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * 环境自检 / 健康检查 Servlet。
 * <p>
 * 一个类映射两个地址（在 web.xml 中配置）：
 * <ul>
 *     <li>{@code /hello}：实验一要求的 Servlet，输出服务器时间 + 自定义信息 + 请求参数回显，
 *         并在 init / doGet / destroy 三处各打一条日志，用于观察 Servlet 生命周期；</li>
 *     <li>{@code /health}：部署后的一键自检页，除了 hello 的信息外，还会尝试获取一次数据库连接，
 *         显示数据库是 UP 还是 DOWN，用于实验七的"部署加固：增加健康检查页面"。</li>
 * </ul>
 * 本类不参与业务逻辑，只用于证明"服务已起来、数据库连得上"。
 * </p>
 *
 * @author 课程设计
 */
public class StatusServlet extends HttpServlet {

    private static final long serialVersionUID = 1L;

    /** 记录容器创建 Servlet 实例的时间，用来证明 init() 只执行一次 */
    private static final LocalDateTime START_TIME = LocalDateTime.now();

    /**
     * 生命周期方法之一：容器创建实例后调用，整个生命周期只调用一次。
     * 故意在这里打印日志，用于实验一观察 Servlet 何时被初始化。
     */
    @Override
    public void init() throws ServletException {
        // getServletContext().log 会写入 Tomcat 的 localhost 日志，便于截图取证
        getServletContext().log("[状态页] init() 被调用：Servlet 实例已创建，START_TIME=" + START_TIME);
    }

    /**
     * 处理 GET 请求：输出服务器时间、运行环境、请求参数、数据库连通性。
     *
     * @param req  请求
     * @param resp 响应
     */
    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp)
            throws ServletException, IOException {
        // 第一处乱码防护：显式设置响应类型和字符集，否则中文会变成问号
        resp.setContentType("text/html;charset=UTF-8");

        // 取请求参数 name（可选），用于演示 getParameter 的用法
        String name = req.getParameter("name");
        if (name == null || name.trim().isEmpty()) {
            name = "同学";
        }

        // 每次请求都打一条日志，用于观察 service() -> doGet() 的调用
        getServletContext().log("[状态页] doGet() 被调用，请求参数 name=" + name);

        // 判断当前访问的是 /hello 还是 /health
        String path = req.getServletPath();
        boolean healthMode = "/health".equals(path);

        // 健康检查模式：尝试拿一次数据库连接
        String dbStatus = "未检查";
        String dbDetail = "";
        if (healthMode) {
            try (Connection conn = DBUtil.getConnection()) {
                if (conn.isValid(3)) {
                    dbStatus = "UP";
                    dbDetail = "数据库连接正常：" + conn.getMetaData().getURL();
                } else {
                    dbStatus = "DOWN";
                    dbDetail = "连接已获取但 isValid() 返回 false";
                }
            } catch (Exception e) {
                dbStatus = "DOWN";
                dbDetail = e.getMessage();
                getServletContext().log("[状态页] 数据库健康检查失败", e);
            }
        }

        PrintWriter out = resp.getWriter();
        out.println("<!DOCTYPE html><html lang=\"zh-CN\"><head><meta charset=\"UTF-8\">");
        out.println("<title>服务状态 - 班级学生成绩管理系统</title>");
        out.println("<style>body{font-family:'Microsoft YaHei',sans-serif;background:#eef2f7;margin:0;padding:40px;}"
                + ".box{max-width:760px;margin:0 auto;background:#fff;border-radius:8px;padding:28px 30px;"
                + "box-shadow:0 2px 10px rgba(30,60,114,.1);}"
                + "h1{font-size:20px;color:#1e3c72;margin:0 0 18px;}"
                + "table{border-collapse:collapse;width:100%;font-size:14px;}"
                + "td{padding:9px 10px;border-bottom:1px solid #e6edf5;}"
                + "td.k{width:170px;color:#5a6b7f;background:#f7fafc;}"
                + ".ok{color:#2f855a;font-weight:700}.bad{color:#c53030;font-weight:700}"
                + ".foot{margin-top:16px;font-size:12px;color:#8494a8}</style></head><body><div class=\"box\">");

        out.println("<h1>" + (healthMode ? "部署健康检查" : "Hello, " + escapeHtml(name) + "！") + "</h1>");
        out.println("<table>");
        row(out, "当前服务器时间", LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")));
        row(out, "Servlet 初始化时间", START_TIME.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")));
        row(out, "应用上下文路径", req.getContextPath());
        row(out, "当前请求地址", escapeHtml(req.getRequestURI()));
        row(out, "Servlet 路径", escapeHtml(path));
        row(out, "Java 版本", System.getProperty("java.version"));
        row(out, "Java 虚拟机", System.getProperty("java.vm.name"));
        row(out, "服务器信息", getServletContext().getServerInfo());
        row(out, "请求参数 name", escapeHtml(name));
        if (healthMode) {
            String cls = "UP".equals(dbStatus) ? "ok" : "bad";
            out.println("<tr><td class=\"k\">数据库状态</td><td><span class=\"" + cls + "\">"
                    + escapeHtml(dbStatus) + "</span><br>" + escapeHtml(dbDetail) + "</td></tr>");
        }
        out.println("</table>");
        out.println("<p class=\"foot\">本页面用于验证服务是否正常运行：/hello 验证 Servlet 与编码，"
                + "/health 额外验证数据库连通性。</p>");
        out.println("</div></body></html>");
    }

    /**
     * 输出一行"键 - 值"表格内容。
     *
     * @param out   输出流
     * @param key   左侧标题
     * @param value 右侧内容
     */
    private void row(PrintWriter out, String key, String value) {
        out.println("<tr><td class=\"k\">" + key + "</td><td>" + (value == null ? "" : value) + "</td></tr>");
    }

    /**
     * 极简 HTML 转义，防止请求参数里的尖括号破坏页面结构。
     *
     * @param s 原始文本
     * @return 转义后的文本
     */
    private String escapeHtml(String s) {
        if (s == null) {
            return "";
        }
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    /**
     * 生命周期方法：容器销毁 Servlet 实例前调用，通常发生在应用停止或重新部署时。
     * 在这里打日志，验证"停止 Tomcat 时会执行 destroy()"。
     */
    @Override
    public void destroy() {
        getServletContext().log("[状态页] destroy() 被调用：Servlet 实例即将被销毁");
    }
}

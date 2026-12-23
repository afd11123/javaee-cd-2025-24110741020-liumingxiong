package com.score.servlet;

import com.score.dao.UserDao;
import com.score.entity.User;
import com.score.filter.AuthFilter;
import com.score.util.AppLogger;

import javax.servlet.ServletException;
import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.servlet.http.HttpSession;
import java.io.IOException;
import java.sql.SQLException;

/**
 * 登录 Servlet，映射路径 /login（在 web.xml 中配置）。
 * <p>
 * GET 请求：转发到登录页面。
 * POST 请求：接收账号密码 → 锁定检查 → 非空校验 → 查库比对 → 写入 Session → 按角色分流。
 * </p>
 *
 * @author 课程设计
 */
public class LoginServlet extends HttpServlet {

    private static final long serialVersionUID = 1L;

    /** 数据访问对象：无状态，可以安全地作为 Servlet 的成员被多线程共享 */
    private final UserDao userDao = new UserDao();

    /** 连续失败多少次后临时锁定 */
    private static final int MAX_FAIL_TIMES = 5;

    /** 锁定时长：5 分钟（毫秒） */
    private static final long LOCK_DURATION_MS = 5 * 60 * 1000L;

    /** Session 中记录"连续失败次数"的键 */
    private static final String SESSION_FAIL_COUNT = "loginFailCount";

    /** Session 中记录"锁定到期时间戳"的键 */
    private static final String SESSION_LOCK_UNTIL = "loginLockUntil";

    /**
     * GET 请求：直接打开登录页。
     * 如果已经登录过，就不再重复登录，直接跳转到对应首页。
     *
     * @param req  请求
     * @param resp 响应
     */
    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp)
            throws ServletException, IOException {
        HttpSession session = req.getSession(false);
        User loginUser = (User) (session == null ? null : session.getAttribute(AuthFilter.LOGIN_USER));
        if (loginUser != null) {
            // 已登录，按角色跳首页，避免重复登录造成 Session 混乱
            resp.sendRedirect(req.getContextPath()
                    + (loginUser.isTeacher() ? "/teacher/score?action=list" : "/student/score"));
            return;
        }
        req.getRequestDispatcher("/login.jsp").forward(req, resp);
    }

    /**
     * POST 请求：执行登录。
     * 任何一步失败都不会直接抛异常给用户，而是带着提示信息回到登录页。
     *
     * @param req  请求
     * @param resp 响应
     */
    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp)
            throws ServletException, IOException {
        // 取参并去空格：手滑输入前后空格是很常见的，这里统一容错
        String username = trim(req.getParameter("username"));
        String password = trim(req.getParameter("password"));

        // 0. 先看是不是处于锁定状态。锁定期间即使密码正确也不放行，
        //    否则暴力尝试只需要在第 6 次猜对就能进，锁定就没意义了
        HttpSession current = req.getSession(true);
        Object lockUntilObj = current.getAttribute(SESSION_LOCK_UNTIL);
        if (lockUntilObj instanceof Long) {
            long lockUntil = (Long) lockUntilObj;
            long now = System.currentTimeMillis();
            if (now < lockUntil) {
                // 向上取整到分钟，避免显示"请 0 分钟后再试"
                long remainMinutes = (lockUntil - now + 59999L) / 60000L;
                fail(req, resp, username, "登录失败次数过多，请 " + remainMinutes + " 分钟后再试。");
                return;
            }
            // 锁定期已过，清掉标记，允许重新尝试
            current.removeAttribute(SESSION_LOCK_UNTIL);
        }

        // 1. 非空校验（前端有 required，后端仍然要校验，因为前端可以被绕过）
        if (username.isEmpty() || password.isEmpty()) {
            failAndCount(req, resp, username, "账号和密码不能为空，请重新输入。");
            return;
        }

        try {
            // 2. 查询用户
            User user = userDao.findByUsername(username);

            // 3. 校验：用户不存在和密码错误给同一个提示，避免被用来枚举账号
            if (user == null || !user.getPassword().equals(password)) {
                failAndCount(req, resp, username, "账号或密码错误，请重新输入。");
                return;
            }

            // 4. 登录成功：先销毁旧 Session 再创建新的，防止会话固定攻击（Session Fixation）
            HttpSession oldSession = req.getSession(false);
            if (oldSession != null) {
                oldSession.invalidate();
            }
            HttpSession session = req.getSession(true);
            // 保存登录用户，后续所有权限判断都依赖这个属性
            session.setAttribute(AuthFilter.LOGIN_USER, user);
            // 30 分钟无操作自动失效
            session.setMaxInactiveInterval(30 * 60);

            // 5. 按角色分流到不同首页
            String target = user.isTeacher() ? "/teacher/score?action=list" : "/student/score";
            resp.sendRedirect(req.getContextPath() + target);

        } catch (SQLException e) {
            // 数据库异常：记录日志（写进 Tomcat 的 localhost 日志），页面只给友好提示
            log("登录时查询数据库失败，username=" + username, e);
            AppLogger.error("登录时查询数据库失败，username=" + username, e);
            fail(req, resp, username, "数据库访问失败，请确认 MySQL 已启动且 db.properties 配置正确。<br>"
                    + "技术细节：" + escapeHtml(e.getMessage()));
        }
    }

    /**
     * 登录失败并累计失败次数。
     * <p>
     * 连续的"账号不存在""密码错误"才计数；数据库异常不计，那是系统故障不是用户猜密码。
     * 累计到次数上限后写入锁定时间戳，5 分钟内不再校验密码。
     * </p>
     * <p>
     * 计数放在 Session 里，好处是不依赖额外存储、登录成功换新 Session 时自然清零；
     * 代价是换个浏览器或清掉 Cookie 就能重置计数。生产环境应该按 IP 或账号在
     * 服务端统一计（例如 Redis 的失效计数器），这一点已如实记录在文档的已知问题里。
     * </p>
     *
     * @param req      请求
     * @param resp     响应
     * @param username 用户已输入的账号
     * @param message  原始失败提示（未达上限时原样展示）
     */
    private void failAndCount(HttpServletRequest req, HttpServletResponse resp, String username, String message)
            throws ServletException, IOException {
        HttpSession session = req.getSession(true);
        Object countObj = session.getAttribute(SESSION_FAIL_COUNT);
        int failed = (countObj instanceof Integer ? (Integer) countObj : 0) + 1;

        if (failed >= MAX_FAIL_TIMES) {
            // 达到上限：记录锁定到期时间，清掉计数，本次直接提示锁定
            session.setAttribute(SESSION_LOCK_UNTIL, System.currentTimeMillis() + LOCK_DURATION_MS);
            session.removeAttribute(SESSION_FAIL_COUNT);
            fail(req, resp, username, "密码连续输错 " + MAX_FAIL_TIMES + " 次，请 5 分钟后再试。");
            return;
        }

        session.setAttribute(SESSION_FAIL_COUNT, failed);
        // 未达上限时保持原有文案不变，避免用户感知不到规则变化
        fail(req, resp, username, message);
    }

    /**
     * 登录失败：把提示信息和用户已输入的账号放回 request，转发回登录页。
     * 转发（forward）而不是重定向，这样能保留 request 中的错误信息。
     *
     * @param req      请求
     * @param resp     响应
     * @param username 用户已输入的账号，用于回填输入框
     * @param message  错误提示
     */
    private void fail(HttpServletRequest req, HttpServletResponse resp, String username, String message)
            throws ServletException, IOException {
        req.setAttribute("errorMessage", message);
        req.setAttribute("username", username);
        req.getRequestDispatcher("/login.jsp").forward(req, resp);
    }

    /**
     * 去掉首尾空格，null 安全。
     *
     * @param value 原始字符串
     * @return 去除首尾空格后的字符串，null 转为空串
     */
    private String trim(String value) {
        return value == null ? "" : value.trim();
    }

    /**
     * 极简 HTML 转义，防止把异常信息里的特殊字符直接拼进页面造成标记错乱。
     *
     * @param value 原始文本
     * @return 转义后的文本
     */
    private String escapeHtml(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;");
    }
}

package com.score.service;

import com.score.entity.Score;
import com.score.entity.SubjectStat;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 成绩业务逻辑层。
 * <p>
 * 为什么需要它：实验要求 Controller—Service—DAO 三层分离，其中 Service 层负责
 * <b>业务规则</b>（例如"分数必须在 0~100""60 分及格""及格率怎么算"），
 * 而 Servlet 只做"收参数、调 Service、选页面"三件事，DAO 只做"存与取"。
 * </p>
 * <p>
 * 放在这里的好处：
 * <ul>
 *     <li>同样的规则被教师端和学生端复用，不用写两遍；</li>
 *     <li>将来要加"修改成绩必须记录修改人"这类规则，只改这一个类；</li>
 *     <li>规则可以单独单元测试，不需要启动 Tomcat。</li>
 * </ul>
 * </p>
 *
 * @author 课程设计
 */
public class ScoreService {

    /** 分数下限 */
    public static final double MIN_SCORE = 0.0;

    /** 分数上限 */
    public static final double MAX_SCORE = 100.0;

    /**
     * 业务规则校验：分数必须在 0~100 之间。
     * <p>DAO 与 JSP 都不做这个判断，规则只有这一处定义，避免"三处校验三个标准"。</p>
     *
     * @param score 待校验的分数
     * @return 校验不通过时返回提示文字；通过返回 null
     */
    public String checkScoreRange(double score) {
        if (score < MIN_SCORE || score > MAX_SCORE) {
            return "分数必须在 " + (int) MIN_SCORE + " ~ " + (int) MAX_SCORE + " 之间，当前为 " + score + "。";
        }
        return null;
    }

    /**
     * 业务规则校验：科目名称不能为空且不超过 100 个字符（与数据库字段长度一致）。
     *
     * @param subject 科目名称
     * @return 校验不通过时返回提示文字；通过返回 null
     */
    public String checkSubject(String subject) {
        if (subject == null || subject.trim().isEmpty()) {
            return "科目名称不能为空。";
        }
        if (subject.trim().length() > 100) {
            return "科目名称不能超过 100 个字符。";
        }
        return null;
    }

    /**
     * 按科目统计：人数、平均分、及格人数、及格率、最高分、最低分。
     * <p>
     * 这是本项目的核心业务计算，<b>完全不使用 SQL 的 COUNT/AVG 等聚合函数</b>，
     * 而是把明细查出来后在 Java 里累加，符合实验要求。
     * </p>
     *
     * @param scores 全部成绩明细
     * @return 每个科目一条统计结果，顺序与明细中科目首次出现的顺序一致
     */
    public List<SubjectStat> buildSubjectStats(List<Score> scores) {
        // LinkedHashMap 保证输出的行顺序稳定，页面刷新时表格不会跳动
        Map<String, List<Score>> grouped = new LinkedHashMap<>();
        for (Score score : scores) {
            String subject = (score.getSubject() == null || score.getSubject().trim().isEmpty())
                    ? "未命名科目" : score.getSubject();
            List<Score> bucket = grouped.get(subject);
            if (bucket == null) {
                bucket = new ArrayList<>();
                grouped.put(subject, bucket);
            }
            bucket.add(score);
        }

        List<SubjectStat> stats = new ArrayList<>();
        for (Map.Entry<String, List<Score>> entry : grouped.entrySet()) {
            List<Score> bucket = entry.getValue();
            int count = bucket.size();
            double sum = 0;
            int passCount = 0;
            double max = Double.NEGATIVE_INFINITY;
            double min = Double.POSITIVE_INFINITY;

            for (Score score : bucket) {
                double value = score.getScore();
                sum += value;
                if (value >= Score.PASS_LINE) {
                    passCount++;
                }
                if (value > max) {
                    max = value;
                }
                if (value < min) {
                    min = value;
                }
            }

            SubjectStat stat = new SubjectStat();
            stat.setSubject(entry.getKey());
            stat.setCount(count);
            stat.setAverage(round(sum / count));
            stat.setPassCount(passCount);
            stat.setPassRate(round(passCount * 100.0 / count));
            stat.setMaxScore(max);
            stat.setMinScore(min);
            stats.add(stat);
        }
        return stats;
    }

    /**
     * 统计及格条数。
     *
     * @param scores 成绩列表
     * @return 及格记录数
     */
    public int countPass(List<Score> scores) {
        int pass = 0;
        for (Score score : scores) {
            if (score.getScore() >= Score.PASS_LINE) {
                pass++;
            }
        }
        return pass;
    }

    /**
     * 计算某个学生的个人汇总（学生端首页卡片使用）。
     *
     * @param scores 该学生的成绩列表
     * @return 长度为 4 的数组：[0]人数 [1]及格数 [2]平均分 [3]及格率(%)
     */
    public double[] summarize(List<Score> scores) {
        int count = scores.size();
        if (count == 0) {
            return new double[]{0, 0, 0, 0};
        }
        double sum = 0;
        int passCount = 0;
        for (Score score : scores) {
            sum += score.getScore();
            if (score.getScore() >= Score.PASS_LINE) {
                passCount++;
            }
        }
        return new double[]{count, passCount, round(sum / count), round(passCount * 100.0 / count)};
    }

    /**
     * 保留两位小数。
     *
     * @param value 原始数值
     * @return 四舍五入到两位小数
     */
    private double round(double value) {
        return Math.round(value * 100.0) / 100.0;
    }
}

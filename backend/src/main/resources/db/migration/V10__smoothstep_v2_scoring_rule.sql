-- Register the smoothstep-v2 rule and its retrained joblib model as the active
-- scoring versions. The Java engine and the Python service already implement
-- smootherstep-v2; without this migration a fresh deployment would keep the
-- smoothstep-v1 rule/model rows from V7, so new runs would be computed with the
-- v2 formula but recorded against v1 metadata, and the v1 model would fail the
-- version/hash match and silently fall back to the rule result.
--
-- Version note: V9 is already used by V9__drop_empty_placeholder_classes.sql
-- (cleanup of V5/V6 numeric placeholder classes), applied to existing databases
-- on 2026-11-24. Reusing version 9 here causes a Flyway checksum mismatch and
-- prevents the application from starting. Future scoring migrations start at 11.
--
-- Historical rows are preserved: scoring_run, scoring_input_snapshot,
-- score_result and audit_event are only appended to, never rewritten. The old
-- rule and model versions stay in the tables as RETIRED for historic runs.

-- 1. Future rows must not silently fall back to the retired v1 formula version.
ALTER TABLE scoring_rule
    ALTER COLUMN formula_version SET DEFAULT 'smoothstep-v2';

-- 2. Register the v2 rule and retire v1. Published runs keep their own
--    scoring_rule_id and are untouched.
INSERT INTO scoring_rule
    (rule_key, version_no, name, paper_method, formula_version,
     standard_group_size, formula_assumptions, feature_schema_json,
     normalization_json, min_score, max_score, status)
VALUES
    (
        'SMOOTHSTEP_SCORE_RULE',
        2,
        '平滑分段差异化评分规则（smootherstep v2）',
        'SMOOTHSTEP',
        'smoothstep-v2',
        4,
        JSON_OBJECT(
            'ruleVersion', 'smoothstep-v2',
            'weightConstraint', 'w_i >= 0; sum(W) = 1',
            'shareConstraint', 'q_ij >= 0; sum_j(Q_ij) = 1 for every assignment part',
            'contributionEquation', 'C = Q * transpose(W); sum(C) = 1',
            'threshold', 'a = 1/p',
            'smoothing', 'H(t) = 10*t^3 - 15*t^4 + 6*t^5 (smootherstep)',
            'lowBranch', 'x <= a: t = x/a; score = 0.5*G + 0.5*G*H(t)',
            'highBranch', 'x > a: t = (x-a)/(1-a); score = G + 10*H(t)',
            'contributionFloorRatio', 0.5,
            'boostCap', 10,
            'scoreClamp', '[0,100]',
            'minScore', 0,
            'maxScore', 100,
            'standardGroupSizeRange', '[1,4]',
            'actualGroupSize', 'not used by the scoring rule or the model',
            'modelScope', 'p=1..4',
            'reviewPolicy', 'teacher must review every member; model output is a suggestion only'
        ),
        JSON_ARRAY(
            JSON_OBJECT('name', '标准人数', 'jsonField', 'standardGroupSize', 'type', 'integer', 'range', '[1,4]'),
            JSON_OBJECT('name', '个人贡献度', 'jsonField', 'contribution', 'type', 'decimal', 'range', '[0,1]'),
            JSON_OBJECT('name', '作业总分', 'jsonField', 'groupScore', 'type', 'decimal', 'range', '[0,100]')
        ),
        JSON_OBJECT(
            'standardGroupSizeRange', '[1,4]',
            'scoreRange', '[0,100]',
            'boostCap', 10,
            'scoreBoundaries', 'min_score = 0.00, max_score = 100.00',
            'actualGroupSizeRole', 'excluded from features and formula'
        ),
        0.00,
        100.00,
        'ACTIVE'
    )
ON DUPLICATE KEY UPDATE
    name = VALUES(name),
    paper_method = VALUES(paper_method),
    formula_version = VALUES(formula_version),
    formula_assumptions = VALUES(formula_assumptions),
    feature_schema_json = VALUES(feature_schema_json),
    normalization_json = VALUES(normalization_json),
    min_score = VALUES(min_score),
    max_score = VALUES(max_score),
    status = VALUES(status);

UPDATE scoring_rule
SET status = 'RETIRED'
WHERE rule_key = 'SMOOTHSTEP_SCORE_RULE' AND version_no = 1 AND status <> 'RETIRED';

SET @gw_v2_rule_id = (
    SELECT id FROM scoring_rule
    WHERE rule_key = 'SMOOTHSTEP_SCORE_RULE' AND version_no = 2
    LIMIT 1
);

-- New runs take the v2 rule by default. Only assignments that still point at
-- the retired v1 rule are moved; a teacher's course-specific rule is untouched.
UPDATE assignment
SET scoring_rule_id = @gw_v2_rule_id
WHERE scoring_rule_id IN (
    SELECT id FROM (SELECT id FROM scoring_rule
                    WHERE rule_key = 'SMOOTHSTEP_SCORE_RULE' AND version_no = 1) AS retired_v1
);

-- 3. Retire the previous joblib model first: model_version has a generated
--    uk_model_one_active key, so two ACTIVE rows with the same model_key cannot coexist.
UPDATE model_version
SET status = 'RETIRED'
WHERE model_key = 'smoothstep-score'
  AND version <> 'smoothstep-xgb-af556dfa87e6'
  AND status IN ('ACTIVE', 'VALIDATED');

-- 4. Register the retrained model as the single active version. Metrics come
--    from artifacts/metrics.json; they measure agreement with the deterministic
--    rule grid, not real classroom marking.
INSERT INTO model_version
    (model_key, version, algorithm, status, artifact_uri, artifact_sha256,
     feature_schema_json, hyperparameters_json, metrics_json, activated_at)
VALUES
    (
        'smoothstep-score',
        'smoothstep-xgb-af556dfa87e6',
        'XGBOOST',
        'ACTIVE',
        'algorithm-service://artifacts/score-model.joblib',
        'af556dfa87e6ede34ee17c7bc8ff5e0be5728a4f896682d2dda384e5a5f2b295',
        JSON_ARRAY('标准人数', '个人贡献度', '作业总分'),
        JSON_OBJECT(
            'selection', 'retrained from the deterministic smoothstep-v2 grid',
            'modelFormat', 'joblib-sklearn',
            'parameters', JSON_OBJECT(
                'n_estimators', 300,
                'max_depth', 6,
                'learning_rate', 0.1,
                'random_state', 42
            ),
            'split', JSON_OBJECT('method', 'train_test_split', 'testSize', 0.2, 'randomState', 42),
            'ruleVersion', 'smoothstep-v2',
            'standardGroupSizeRange', '[1,4]',
            'scoreRange', '[0,100]',
            'datasetRows', 8484
        ),
        JSON_OBJECT(
            'eligibility', 'ELIGIBLE',
            'holdout', JSON_OBJECT('rmse', 0.30794996263423297,
                                   'mae', 0.2070251846062631,
                                   'r2', 0.9998873682166028),
            'thresholds', JSON_OBJECT('rmseMax', 1.0, 'maeMax', 0.8, 'r2Min', 0.99),
            'datasetRows', 8484,
            'note', 'Measured against the deterministic smoothstep-v2 rule grid, not real student data.'
        ),
        CURRENT_TIMESTAMP(3)
    )
ON DUPLICATE KEY UPDATE
    algorithm = VALUES(algorithm),
    status = VALUES(status),
    artifact_uri = VALUES(artifact_uri),
    artifact_sha256 = VALUES(artifact_sha256),
    feature_schema_json = VALUES(feature_schema_json),
    hyperparameters_json = VALUES(hyperparameters_json),
    metrics_json = VALUES(metrics_json);

-- 5. Append an audit event for the version switch; historic events stay intact.
INSERT INTO audit_event (event_type, actor_role, actor_id, aggregate_type, aggregate_id, detail_json)
SELECT 'SCORING_VERSION_MIGRATED', 'SYSTEM', NULL, 'SCORING_RULE', 'SMOOTHSTEP_SCORE_RULE:2',
       JSON_OBJECT('ruleVersion', 'smoothstep-v2',
                   'modelVersion', 'smoothstep-xgb-af556dfa87e6',
                   'modelSha256', 'af556dfa87e6ede34ee17c7bc8ff5e0be5728a4f896682d2dda384e5a5f2b295',
                   'migration', 'V10__smoothstep_v2_scoring_rule.sql')
WHERE NOT EXISTS (
    SELECT 1 FROM audit_event
    WHERE event_type = 'SCORING_VERSION_MIGRATED'
      AND aggregate_id = 'SMOOTHSTEP_SCORE_RULE:2'
);

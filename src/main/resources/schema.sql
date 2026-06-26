CREATE TABLE IF NOT EXISTS artifact_source (
  artifact_path VARCHAR(1024) PRIMARY KEY,
  upstream_id   VARCHAR(255) NOT NULL,
  updated_at    TIMESTAMP NOT NULL
);

CREATE TABLE IF NOT EXISTS upstream_result_cache (
  artifact_path VARCHAR(1024) NOT NULL,
  upstream_id   VARCHAR(255) NOT NULL,
  result_type   VARCHAR(32) NOT NULL,
  expires_at    TIMESTAMP NOT NULL,
  status_code   INT,
  message       VARCHAR(1024),
  updated_at    TIMESTAMP NOT NULL,
  PRIMARY KEY (artifact_path, upstream_id)
);

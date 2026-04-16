@echo off
REM 使用 Docker Compose 中的 PostgreSQL 持久化数据（见仓库根目录 LOCAL_PERSIST.md）
cd /d "%~dp0"
set APP_SECURITY_API_KEY=dev-seed-key-change-me
mvn spring-boot:run -Dspring-boot.run.arguments=--spring.profiles.active=localpg

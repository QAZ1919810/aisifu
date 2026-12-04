@echo off
title AISIFU MySQL (port 3307)
echo Starting project-local MySQL instance on port 3307...
echo Data dir: D:\AISIFU\.data\mysql
echo Close this window to stop the database.
echo.
"D:\MYSQL\MYSQL\bin\mysqld.exe" --no-defaults --datadir="D:\AISIFU\.data\mysql" --basedir="D:\MYSQL\MYSQL" --port=3307 --mysqlx=0 --console --log-error="D:\AISIFU\.data\mysql\err.log"
pause

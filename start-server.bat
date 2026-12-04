@echo off
title AISIFU Server (8080)
cd /d D:\AISIFU\code\aisifu-server
echo Starting backend on http://127.0.0.1:8080 ...
java -jar target\aisifu-server-0.1.0.jar
pause

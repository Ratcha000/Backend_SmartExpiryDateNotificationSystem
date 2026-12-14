# build ไฟล์ jar บน Mac (deploy.sh ทำให้) แล้วค่อยสร้าง image บน VM
# เพราะ Maven build บน VM ที่มี RAM 1 GB จะหน่วยความจำไม่พอ
FROM eclipse-temurin:21-jre

WORKDIR /app
COPY app.jar app.jar

EXPOSE 8080

ENTRYPOINT ["java", "-jar", "/app/app.jar"]

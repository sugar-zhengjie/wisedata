# IDE / JDK 设置（Java 21）

工程要求 **JDK 21**（与根 `pom.xml` 中 `java.version`、Enforcer 规则一致）。

## IntelliJ IDEA

1. **File → Project Structure → Project**  
   - SDK：**21**（没有则 **Add JDK** 指向本机 JDK 21，如 `C:\env\jdk\ms-21.0.12.1`）  
   - Language level：**21**
2. **Modules** 中逐个模块（含 `wisedata-common`）  
   - **Module SDK** 选 **Project SDK**（不要 `<No SDK>`）
3. **Maven** 工具窗口 → **Reload All Maven Projects**（导入根目录 `pom.xml` 或 `backend/pom.xml`）
4. **Settings → Build → Build Tools → Maven → Importing**  
   - **JDK for importer**：**Use Project JDK**

若仍提示「没有为模块指定 JDK」：关闭工程 → 删除本目录下 `.idea`（若未纳入 Git）→ 用 **Open** 打开仓库根 `pom.xml` 重新导入。

## Cursor / VS Code（Java 扩展）

1. 安装 **Extension Pack for Java**
2. 命令面板：**Java: Configure Java Runtime**，添加 JDK 21 并设为默认
3. `.vscode/settings.json` 中可将 `java.jdt.ls.java.home` 设为本机 JDK 21 路径
4. **Java: Clean Java Language Server Workspace**，再 Reload

## 命令行（验证）

```powershell
$env:JAVA_HOME = 'C:\path\to\jdk-21'
cd data-agent
mvn -version
mvn clean test
```

Maven 能通过而 IDE 仍报错时，几乎都是 **IDE 未绑定 Project JDK 或未 Reload Maven**。
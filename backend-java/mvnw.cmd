@REM ----------------------------------------------------------------------------
@REM Licensed to the Apache Software Foundation (ASF)
@REM Maven Start Up Batch script
@REM ----------------------------------------------------------------------------

@IF "%__MVNW_ARG0_NAME__%"=="" (SET "BASE_DIR=%~dp0")

@SET MAVEN_PROJECTBASEDIR=%BASE_DIR%
@SET MAVEN_WRAPPER_JAR=%BASE_DIR%.mvn\wrapper\maven-wrapper.jar
@SET MAVEN_WRAPPER_PROPERTIES=%BASE_DIR%.mvn\wrapper\maven-wrapper.properties

@SET /p DISTRIBUTION_URL=<NUL
@FOR /F "tokens=2 delims==" %%G IN ('findstr /i "distributionUrl" "%MAVEN_WRAPPER_PROPERTIES%"') DO (
    @SET DISTRIBUTION_URL=%%G
)

@IF NOT EXIST "%MAVEN_WRAPPER_JAR%" (
    @SET /p WRAPPER_URL=<NUL
    @FOR /F "tokens=2 delims==" %%G IN ('findstr /i "wrapperUrl" "%MAVEN_WRAPPER_PROPERTIES%"') DO (
        @SET WRAPPER_URL=%%G
    )
    @curl -o "%MAVEN_WRAPPER_JAR%" "!WRAPPER_URL!" 2>NUL
)

@IF NOT "%JAVA_HOME%"=="" (
    @SET JAVA_CMD=%JAVA_HOME%\bin\java.exe
) ELSE (
    @SET JAVA_CMD=java
)

@SET MAVEN_USER_HOME=%USERPROFILE%\.m2
@SET MAVEN_DIST_DIR=%MAVEN_USER_HOME%\wrapper\dists

"%JAVA_CMD%" ^
  %MAVEN_OPTS% ^
  -classpath "%MAVEN_WRAPPER_JAR%" ^
  "-Dmaven.home=%MAVEN_HOME%" ^
  "-Dmaven.multiModuleProjectDirectory=%MAVEN_PROJECTBASEDIR%" ^
  org.apache.maven.wrapper.MavenWrapperMain %*

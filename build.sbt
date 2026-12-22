ThisBuild / scalaVersion := "3.3.4"
ThisBuild / organization := "posttrade"
ThisBuild / version      := "0.1.0-SNAPSHOT"

lazy val root = (project in file("."))
  .settings(
    name := "settlement-netting-engine",
    libraryDependencies ++= Seq(
      "org.typelevel" %% "cats-core"         % "2.12.0",
      "org.typelevel" %% "cats-effect"       % "3.5.7",
      "co.fs2"        %% "fs2-core"          % "3.11.0",
      "co.fs2"        %% "fs2-io"            % "3.11.0",
      "org.scalameta" %% "munit"             % "1.0.3" % Test,
      "org.typelevel" %% "munit-cats-effect" % "2.0.0" % Test,
      "org.scalameta" %% "munit-scalacheck"  % "1.0.0" % Test
    ),
    scalacOptions ++= Seq("-deprecation", "-feature", "-unchecked", "-Wunused:imports"),
    Compile / run / fork := true
  )

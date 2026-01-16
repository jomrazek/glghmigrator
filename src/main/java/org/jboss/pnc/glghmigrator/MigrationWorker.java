package org.jboss.pnc.glghmigrator;

import org.gitlab4j.api.GitLabApi;
import org.gitlab4j.api.models.Project;
import org.jboss.pnc.glghmigrator.gh.Github;
import org.jboss.pnc.glghmigrator.gl.Gitlab;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;

import static org.jboss.pnc.glghmigrator.Migrator.getAndRemove;

public class MigrationWorker implements Runnable {

    private static final Logger log = LoggerFactory.getLogger(MigrationWorker.class);

    private Gitlab gitlab;

    private Github github;

    private boolean longClone;


    public MigrationWorker(Gitlab gitlab, Github github, boolean longClone) {
        this.gitlab = gitlab;
        this.github = github;
        this.longClone = longClone;
    }

    @Override
    public void run() {

        while (!Thread.currentThread().isInterrupted()) {

            try {
                Project project = getAndRemove();
                if (project == null) {
                    break;
                }
                log.info("Migrating project: {}", project.getPath());
                String ghName = gitlab.renameGLtoGH(project);
                String folderName = "./tmp/" + ghName;
                try {
                    github.migrateGLProject(project, ghName, folderName, longClone);
                } catch (IOException e) {
                    if (!e.getMessage().contains("Cannot delete file:")) {
                        throw new RuntimeException(e);
                    } else {
                        log.error(e.getMessage());
                    }
                }

            } catch (Exception e) {
                log.error(e.getMessage());
            }
        }
    }
}

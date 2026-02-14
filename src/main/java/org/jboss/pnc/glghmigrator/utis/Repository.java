package org.jboss.pnc.glghmigrator.utis;

import org.gitlab4j.api.models.Project;
import org.kohsuke.github.GHRepository;

public class Repository {

    long id;

    Project glRepo;

    GHRepository ghRepo;

    public Repository(Project project) {
        this.id = project.getId();
        this.glRepo = project;
    }

    public Repository(Project project, GHRepository ghRepo) {
        this.id = project.getId();
        this.glRepo = project;
        this.ghRepo = ghRepo;
    }

    @Override
    public String toString() {
        return "Repository{" +
                "id=" + id +
                ", glRepo=" + glRepo +
                ", ghRepo=" + ghRepo +
                '}';
    }

    public long getId() {
        return id;
    }

    public Project getGlRepo() {
        return glRepo;
    }

    public GHRepository getGhRepo() {
        return ghRepo;
    }

    public void setGhRepo(GHRepository ghRepo) {
        this.ghRepo = ghRepo;
    }
}

package org.jboss.pnc.glghmigrator.gl;

import org.gitlab4j.api.GitLabApi;
import org.gitlab4j.api.GitLabApiException;
import org.gitlab4j.api.models.GroupProjectsFilter;
import org.gitlab4j.api.models.Project;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

public class Gitlab {

    private static final Logger log = LoggerFactory.getLogger(Gitlab.class);

    private GitLabApi gitlabApi;
    private long groupId;

    public Gitlab(GitLabApi gitlabApi, long groupId) {
        this.gitlabApi = gitlabApi;
        this.groupId = groupId;
    }

    public long getGroupId() {
        return groupId;
    }

    public List<Project> getGLProjects(long groupId) throws GitLabApiException {
        log.info("Getting GL projects...");

        GroupProjectsFilter projectsFilter = new GroupProjectsFilter();
        projectsFilter.withIncludeSubGroups(Boolean.TRUE);
        List<Project> projects = gitlabApi.getGroupApi().getProjects(groupId, projectsFilter);
        log.info("Projects loaded: {}", projects.size());
        return projects;
    }

    /**
     * Create repository name used in Github from existing Gitlab name
     *
     * @param project
     * @return
     */
    public String renameGLtoGH(Project project) {
        String glName = project.getPathWithNamespace();
        String glGroupName = project.getPathWithNamespace().split("/")[0];
        String ghName = glName.replace(glGroupName + "/", "");
        return ghName.replace("/", "-");
    }


}
